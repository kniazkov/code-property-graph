/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Validates the whole invocation before reading the input or opening outputs. */
record CommandLine(Language language, Path input, Path json, Path svg, Set<Relation> relations) {
    private static final Set<String> OPTIONS = Set.of("--language", "--json", "--svg", "--svg-relations");

    static CommandLine parse(final String[] args) throws IOException {
        final Map<String, String> values = new LinkedHashMap<>();
        final List<String> inputs = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            final String arg = args[i];
            if (!arg.startsWith("-")) {
                inputs.add(arg);
                continue;
            }
            if (!OPTIONS.contains(arg)) {
                throw new IllegalArgumentException("Unknown option: " + arg);
            }
            if (++i == args.length || args[i].startsWith("--") || args[i].isEmpty()) {
                throw new IllegalArgumentException("Missing value for " + arg);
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
        if (values.containsKey("--svg-relations") && svg == null) {
            throw new IllegalArgumentException("--svg-relations requires --svg");
        }
        distinct(input, json);
        distinct(input, svg);
        distinct(json, svg);
        return new CommandLine(Language.CPP03, input, json, svg, relations(values.get("--svg-relations")));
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
