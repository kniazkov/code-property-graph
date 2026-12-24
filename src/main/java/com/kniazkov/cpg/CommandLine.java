/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.parser.cpp.CppCharacterProfile;
import com.kniazkov.cpg.parser.cpp.CppCharacterFallback;
import com.kniazkov.cpg.parser.cpp.CppFloatingFormat;
import com.kniazkov.cpg.parser.cpp.CppFloatingProfile;
import com.kniazkov.cpg.parser.cpp.CppExecutionEncoding;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.parser.cpp.CppNarrowStringEncoding;
import com.kniazkov.cpg.parser.TranslationUnitOptions.MacroOperation;
import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.TypeFactory;
import com.kniazkov.cpg.visualization.ViewOptions;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Validates the whole invocation before reading the input or opening outputs. */
record CommandLine(Language language, Path input, Path json, Path svg, ViewOptions view,
                   TranslationUnitOptions translationUnit) {
    private static final Set<String> OPTIONS = Set.of("--language", "--json", "--svg", "--svg-relations",
        "--working-directory", "--cpp-data-model", "--cpp-character-profile", "--cpp-narrow-string-encoding", "--cpp-plain-char", "--cpp-char-fallback", "--cpp-wchar-fallback", "--cpp-float-format", "--cpp-double-format", "--cpp-long-double-format", "--translation-instant", "--max-include-depth", "--allow-missing-header", "--svg-template", "--svg-root-type", "--svg-root-property", "--svg-max-depth");

    static CommandLine parse(final String[] args) throws IOException {
        final Map<String, String> values = new LinkedHashMap<>();
        final List<ViewOptions.Filter> filters = new ArrayList<>();
        final List<String> inputs = new ArrayList<>();
        final List<Path> includeDirectories = new ArrayList<>();
        final List<MacroOperation> macros = new ArrayList<>();
        final Set<String> allowedMissingHeaders = new HashSet<>();
        for (int i = 0; i < args.length; i++) {
            final String arg = args[i];
            if (!arg.startsWith("-")) {
                inputs.add(arg);
                continue;
            }
            if (arg.startsWith("-I") || arg.startsWith("-D") || arg.startsWith("-U")) {
                final String flag = arg.substring(0, 2);
                final String value;
                if (arg.length() > 2) {
                    value = arg.substring(2);
                } else {
                    if (++i == args.length || args[i].isEmpty() || args[i].startsWith("-")) {
                        throw new IllegalArgumentException("Missing value for " + flag);
                    }
                    value = args[i];
                }
                // Keep operations interleaved; grouping -D and -U by flag changes their meaning.
                switch (flag) {
                    case "-I" -> includeDirectories.add(Path.of(value));
                    case "-D" -> macros.add(MacroOperation.define(value));
                    case "-U" -> macros.add(MacroOperation.undefine(value));
                    default -> throw new AssertionError(flag);
                }
                continue;
            }
            if (!OPTIONS.contains(arg)) {
                throw new IllegalArgumentException("Unknown option: " + arg);
            }
            if (++i == args.length || args[i].startsWith("--") || args[i].isEmpty()) {
                throw new IllegalArgumentException("Missing value for " + arg);
            }
            if (arg.equals("--allow-missing-header")) {
                allowedMissingHeaders.add(args[i]);
                continue;
            }
            if (arg.equals("--svg-root-property")) {
                int equals = args[i].indexOf('=');
                if (equals < 1) {
                    throw new IllegalArgumentException("Expected --svg-root-property name=value");
                }
                filters.add(new ViewOptions.Filter(args[i].substring(0, equals), args[i].substring(equals + 1)));
                continue;
            }
            if (values.putIfAbsent(arg, args[i]) != null) {
                throw new IllegalArgumentException("Repeated option: " + arg);
            }
        }
        if (!values.containsKey("--language")) {
            throw new IllegalArgumentException("Specify --language cpp03");
        }
        if (!values.get("--language").equals("cpp03")) {
            throw new IllegalArgumentException("Unsupported --language: " + values.get("--language"));
        }
        if (inputs.size() != 1 || inputs.getFirst().isEmpty()) {
            throw new IllegalArgumentException("Expected one input file");
        }
        final Path input = Path.of(inputs.getFirst());
        final Path json = values.containsKey("--json") ? Path.of(values.get("--json")) : null;
        final Path svg = values.containsKey("--svg") ? Path.of(values.get("--svg")) : null;
        if (svg == null && (!filters.isEmpty() || values.keySet().stream().anyMatch(k -> k.startsWith("--svg-")))) {
            throw new IllegalArgumentException("SVG options require --svg");
        }
        var options = new TranslationUnitOptions(Path.of(values.getOrDefault("--working-directory", "")),
            includeDirectories, macros, Map.of(), includeDepth(values.get("--max-include-depth")), allowedMissingHeaders);
        var model = switch (values.getOrDefault("--cpp-data-model", "lp64")) {
            case "ilp32" -> CppTargetDataModel.ILP32;
            case "lp64" -> CppTargetDataModel.LP64;
            default -> throw new IllegalArgumentException("--cpp-data-model requires ilp32 or lp64");
        };
        if (values.containsKey("--cpp-character-profile")) {
            model = model.withCharacterProfile(switch (values.get("--cpp-character-profile")) {
                case "latin1-wchar16" -> CppCharacterProfile.LATIN1_WCHAR16;
                case "latin1-wchar32" -> CppCharacterProfile.LATIN1_WCHAR32;
                case "ascii-wchar16" -> CppCharacterProfile.LATIN1_WCHAR16.withNarrow(CppExecutionEncoding.ASCII);
                case "ascii-wchar32" -> CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII);
                default -> throw new IllegalArgumentException(
                    "--cpp-character-profile requires latin1-wchar16, latin1-wchar32, ascii-wchar16 or ascii-wchar32");
            });
        }
        if (values.containsKey("--cpp-plain-char")) {
            model = model.withPlainCharSigned(switch (values.get("--cpp-plain-char")) {
                case "signed" -> true;
                case "unsigned" -> false;
                default -> throw new IllegalArgumentException("--cpp-plain-char requires signed or unsigned");
            });
        }
        if (values.containsKey("--cpp-char-fallback") || values.containsKey("--cpp-wchar-fallback")) {
            model = model.withCharacterProfile(model.characterProfile().withFallback(new CppCharacterFallback(
                CppCharacterFallback.parse(values.getOrDefault("--cpp-char-fallback", "")),
                CppCharacterFallback.parse(values.getOrDefault("--cpp-wchar-fallback", "")))));
        }
        if (values.containsKey("--cpp-float-format") || values.containsKey("--cpp-double-format")
            || values.containsKey("--cpp-long-double-format")) {
            final var defaults = model.floatingProfile();
            model = model.withFloatingProfile(new CppFloatingProfile(
                floatingFormat(values, "--cpp-float-format", defaults.floatFormat()),
                floatingFormat(values, "--cpp-double-format", defaults.doubleFormat()),
                floatingFormat(values, "--cpp-long-double-format", defaults.longDoubleFormat())));
        }
        if (values.containsKey("--cpp-narrow-string-encoding")) {
            model = model.withNarrowStringEncoding(switch (values.get("--cpp-narrow-string-encoding")) {
                case "single-code" -> CppNarrowStringEncoding.SINGLE_CODE;
                case "utf8" -> CppNarrowStringEncoding.UTF8;
                default -> throw new IllegalArgumentException("--cpp-narrow-string-encoding requires single-code or utf8");
            });
        }
        options = options.withCppDataModel(model);
        final String instant = values.get("--translation-instant");
        if (instant != null) {
            try {
                options = options.withTranslationInstant(Instant.parse(instant));
            } catch (final DateTimeParseException | IllegalArgumentException invalid) {
                throw new IllegalArgumentException("--translation-instant requires an ISO-8601 instant with a four-digit UTC year", invalid);
            }
        }
        final Path resolvedInput = Path.of(options.resolve(input.toString()));
        distinct(resolvedInput, json);
        distinct(resolvedInput, svg);
        distinct(json, svg);
        return new CommandLine(Language.CPP03, input, json, svg, view(values, filters), options);
    }

    private static CppFloatingFormat floatingFormat(final Map<String, String> values, final String flag,
                                                     final CppFloatingFormat fallback) {
        if (!values.containsKey(flag)) {
            return fallback;
        }
        return switch (values.get(flag)) {
            case "binary32" -> CppFloatingFormat.BINARY32;
            case "binary64" -> CppFloatingFormat.BINARY64;
            case "binary80" -> CppFloatingFormat.BINARY80;
            case "binary128" -> CppFloatingFormat.BINARY128;
            case "unknown" -> CppFloatingFormat.UNKNOWN;
            default -> throw new IllegalArgumentException(flag + " requires binary32, binary64, binary80, binary128 or unknown");
        };
    }

    private static int includeDepth(final String value) {
        if (value == null) {
            return TranslationUnitOptions.DEFAULT_MAX_INCLUDE_DEPTH;
        }
        try {
            final int depth = Integer.parseInt(value);
            if (depth >= 0) {
                return depth;
            }
        } catch (final NumberFormatException invalid) {
            // Use one CLI error for malformed and out-of-range values.
        }
        throw new IllegalArgumentException("--max-include-depth requires a non-negative integer");
    }

    private static ViewOptions view(Map<String, String> values, List<ViewOptions.Filter> filters) {
        var template = switch (values.getOrDefault("--svg-template", "full")) {
            case "full" -> ViewOptions.Template.FULL;
            case "outline" -> ViewOptions.Template.OUTLINE;
            case "subtrees" -> ViewOptions.Template.SUBTREES;
            default -> throw new IllegalArgumentException("Unknown --svg-template: " + values.get("--svg-template"));
        };
        if (template != ViewOptions.Template.SUBTREES && (!filters.isEmpty()
                || values.containsKey("--svg-root-type") || values.containsKey("--svg-max-depth"))) {
            throw new IllegalArgumentException("--svg-root-type, --svg-root-property and --svg-max-depth require --svg-template subtrees");
        }
        String type = values.get("--svg-root-type");
        AbstractType rootType = type == null ? null : TypeFactory.instance().resolve(type)
            .orElseThrow(() -> new IllegalArgumentException("Unknown --svg-root-type: " + type));
        int depth = Integer.MAX_VALUE;
        if (values.containsKey("--svg-max-depth")) {
            String raw = values.get("--svg-max-depth");
            if (!raw.matches("[0-9]+")) {
                throw new IllegalArgumentException("Invalid --svg-max-depth: " + raw);
            }
            depth = new BigInteger(raw).min(BigInteger.valueOf(Integer.MAX_VALUE)).intValue();
        }
        return new ViewOptions(template, relations(values.get("--svg-relations")), rootType, filters, depth);
    }

    private static Set<Relation> relations(final String value) {
        if (value == null) {
            return EnumSet.allOf(Relation.class);
        }
        var result = EnumSet.noneOf(Relation.class);
        if (!value.equals("none")) {
            for (String name : value.split(",", -1)) {
                try {
                    result.add(Relation.valueOf(name));
                } catch (IllegalArgumentException unknown) {
                    throw new IllegalArgumentException("Unknown --svg-relations value: " + name);
                }
            }
        }
        return Set.copyOf(result);
    }

    private static void distinct(final Path first, final Path second) throws IOException {
        if (first != null && second != null && (first.toAbsolutePath().normalize().equals(second.toAbsolutePath().normalize())
            || Files.exists(first) && Files.exists(second) && Files.isSameFile(first, second))) {
            throw new IllegalArgumentException("Input and output paths must be distinct: " + second);
        }
    }
}
