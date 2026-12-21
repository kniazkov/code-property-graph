/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AbsoluteIncludeMappingTest {
    @Test
    void exactMappingsReadOnlySuppliedKeysAndNeverSearchForUnmappedNames() {
        final var backing = SourceProvider.inMemory(Map.of("provided/a.h", "int first();",
            "provided/b.h", "int second();", "src/local.h", "int local();"));
        final var requests = new ArrayList<String>();
        final var config = ParserConfiguration.builder(Language.CPP03).sourceProvider(path -> {
            requests.add(path);
            return backing.read(path);
        }).build();
        try (var parser = new Parser(config)) {
            final var options = new TranslationUnitOptions(Path.of(""), List.of(Path.of("unused")), List.of(),
                Map.of("/virtual/a.h", "provided/a.h", "/virtual/b.h", "provided/b.h",
                    "/virtual/missing.h", "provided/missing.h"));
            final var graph = parser.parse(new StringSource("src/main.cpp", """
                #include "/virtual/a.h"
                #include </virtual/b.h>
                #include "/virtual/./a.h"
                #include </virtual/A.h>
                #include </virtual/missing.h>
                #define GENERATED "/virtual/a.h"
                #include GENERATED
                #include "local.h"
                int tail();
                """), options);
            assertEquals(List.of("provided/a.h", "provided/b.h", "provided/missing.h", "src/local.h"), requests);
            assertEquals(List.of("first", "second", "local", "tail"),
                ((TranslationUnit) graph.root()).functions().stream().map(function -> function.name()).toList());
            assertEquals(List.of("preprocessing.includeNotFound", "preprocessing.invalidInclude", "preprocessing.invalidInclude",
                "preprocessing.invalidInclude"),
                DiagnosticCollector.collect(graph).stream().map(d -> d.code()).sorted().toList());
            final var entered = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                .filter(d -> graph.property(d, DirectiveOccurrence.INCLUDE_ENTRY_PATH).isPresent()).toList();
            assertEquals(List.of("provided/a.h", "provided/b.h", "src/local.h"), entered.stream()
                .map(d -> graph.property(d, DirectiveOccurrence.INCLUDE_ENTRY_PATH).orElseThrow()).sorted().toList());
        }
    }

    @Test
    void mappingTargetsCannotBeRootedOrEscapeTheProviderDirectory() {
        assertThrows(IllegalArgumentException.class, () -> new TranslationUnitOptions(Path.of(""), List.of(), List.of(),
            Map.of("/virtual/a.h", "/virtual/b.h")));
        assertThrows(IllegalArgumentException.class, () -> new TranslationUnitOptions(Path.of(""), List.of(), List.of(),
            Map.of("/virtual/a.h", "../b.h")));
    }
}
