/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.parser.cpp.CppIdentifier;
import com.kniazkov.cpg.parser.cpp.Cpp03Words;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.Set;

/** Immutable source and target settings for one translation unit. */
public record TranslationUnitOptions(Path workingDirectory, List<Path> includeDirectories,
                                     List<MacroOperation> macroOperations, Map<String, String> absoluteIncludes, int maxIncludeDepth,
                                     Set<String> allowedMissingHeaders, Instant translationInstant,
                                     CppTargetDataModel cppDataModel) {
    public static final int DEFAULT_MAX_INCLUDE_DEPTH = 256;
    public static final TranslationUnitOptions DEFAULT = new TranslationUnitOptions(Path.of(""), List.of(), List.of());

    public TranslationUnitOptions(final Path workingDirectory, final List<Path> includeDirectories,
                                  final List<MacroOperation> macroOperations) {
        this(workingDirectory, includeDirectories, macroOperations, Map.of());
    }

    public TranslationUnitOptions(final Path workingDirectory, final List<Path> includeDirectories,
                                  final List<MacroOperation> macroOperations, final Map<String, String> absoluteIncludes) {
        this(workingDirectory, includeDirectories, macroOperations, absoluteIncludes, DEFAULT_MAX_INCLUDE_DEPTH);
    }

    public TranslationUnitOptions(final Path workingDirectory, final List<Path> includeDirectories,
                                  final List<MacroOperation> macroOperations, final Map<String, String> absoluteIncludes,
                                  final int maxIncludeDepth) {
        this(workingDirectory, includeDirectories, macroOperations, absoluteIncludes, maxIncludeDepth, Set.of());
    }

    public TranslationUnitOptions(final Path workingDirectory, final List<Path> includeDirectories,
                                  final List<MacroOperation> macroOperations, final Map<String, String> absoluteIncludes,
                                  final int maxIncludeDepth, final Set<String> allowedMissingHeaders) {
        this(workingDirectory, includeDirectories, macroOperations, absoluteIncludes, maxIncludeDepth,
            allowedMissingHeaders, null);
    }

    /** Preserves the original constructor with the fixed default C++ target. */
    public TranslationUnitOptions(final Path workingDirectory, final List<Path> includeDirectories,
                                  final List<MacroOperation> macroOperations, final Map<String, String> absoluteIncludes,
                                  final int maxIncludeDepth, final Set<String> allowedMissingHeaders,
                                  final Instant translationInstant) {
        this(workingDirectory, includeDirectories, macroOperations, absoluteIncludes, maxIncludeDepth,
            allowedMissingHeaders, translationInstant, CppTargetDataModel.DEFAULT);
    }

    /** Copies these options with a different ordinary-language C++ data model. */
    public TranslationUnitOptions withCppDataModel(final CppTargetDataModel model) {
        return new TranslationUnitOptions(workingDirectory, includeDirectories, macroOperations, absoluteIncludes,
            maxIncludeDepth, allowedMissingHeaders, translationInstant, model);
    }

    /** Copies these options with a fixed UTC instant instead of sampling the parser's clock. */
    public TranslationUnitOptions withTranslationInstant(final Instant instant) {
        return new TranslationUnitOptions(workingDirectory, includeDirectories, macroOperations, absoluteIncludes,
            maxIncludeDepth, allowedMissingHeaders, Objects.requireNonNull(instant, "instant"), cppDataModel);
    }

    public TranslationUnitOptions {
        Objects.requireNonNull(cppDataModel, "cppDataModel");
        if (translationInstant != null && (translationInstant.isBefore(Instant.parse("0001-01-01T00:00:00Z"))
            || !translationInstant.isBefore(Instant.parse("+10000-01-01T00:00:00Z")))) {
            throw new IllegalArgumentException("Translation instant requires a four-digit UTC year from 0001 to 9999");
        }
        if (maxIncludeDepth < 0) {
            throw new IllegalArgumentException("Include depth must be a non-negative integer");
        }
        Objects.requireNonNull(workingDirectory, "workingDirectory");
        includeDirectories = List.copyOf(includeDirectories);
        macroOperations = List.copyOf(macroOperations);
        allowedMissingHeaders = Set.copyOf(allowedMissingHeaders);
        if (allowedMissingHeaders.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("Allowed missing header names must not be blank");
        }
        absoluteIncludes = Map.copyOf(absoluteIncludes);
        absoluteIncludes.forEach((literal, resource) -> {
            final Path target = Path.of(resource);
            final Path relative = target.normalize();
            // The mapping is an allowlist of provider keys, never of filesystem roots.
            if (!Path.of(literal).isAbsolute() || target.getRoot() != null
                || relative.toString().isEmpty() || relative.startsWith("..")) {
                throw new IllegalArgumentException("Invalid explicit include mapping");
            }
        });
    }

    /** Resolve a relative path without changing the provider's default path spelling. */
    public String resolve(final String path) {
        return workingDirectory.toString().isEmpty() ? path : workingDirectory.resolve(path).toString();
    }

    /** Resolve include directories in their original order, preserving repeats. */
    public List<Path> resolvedIncludeDirectories() {
        return includeDirectories.stream().map(workingDirectory::resolve).toList();
    }

    /** A name and replacement, or a null replacement to remove the name. */
    public record MacroOperation(String name, String replacement) {
        public MacroOperation {
            Objects.requireNonNull(name, "name");
            if (!CppIdentifier.validWrittenName(name) || Cpp03Words.isAlternativeOperator(name)) {
                throw new IllegalArgumentException("Invalid macro name: " + name);
            }
            if (replacement != null && (replacement.indexOf('\r') >= 0 || replacement.indexOf('\n') >= 0)) {
                throw new IllegalArgumentException("Initial macro replacement must fit on one line: " + name);
            }
        }

        public static MacroOperation define(final String argument) {
            final int equals = argument.indexOf('=');
            return equals < 0 ? new MacroOperation(argument, "1")
                : new MacroOperation(argument.substring(0, equals), argument.substring(equals + 1));
        }

        public static MacroOperation undefine(final String name) {
            return new MacroOperation(name, null);
        }
    }
}
