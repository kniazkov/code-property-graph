/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IncludeIdentityTest {
    @Test
    void confinedRelativeAliasesKeepSpellingAndDistinctResourcesWithEqualText() throws Exception {
        final var backing = SourceProvider.inMemory(Map.of("src/alpha.h", "", "src/beta.h", "", "src/Alpha.h", ""));
        assertTrue(backing.read("src/./alpha.h").isEmpty());
        final var requests = new ArrayList<String>();
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(path -> {
            requests.add(path);
            return backing.read(path);
        }).build())) {
            final var g = parser.parse(new StringSource("src/main.cpp", """
                #include "alpha.h"
                #include "./alpha.h"
                #include "sub/../beta.h"
                #include "Alpha.h"
                #include "/virtual/sample.h"
                #include </virtual/sample.h>
                int tail();
                """));
            assertEquals(List.of("src/alpha.h", "src/alpha.h", "src/beta.h", "src/Alpha.h"), requests);
            final var copy = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(g));
            final var inputs = includes(copy);
            assertEquals(List.of("\"alpha.h\"", "\"./alpha.h\"", "\"sub/../beta.h\"", "\"Alpha.h\""), inputs.stream()
                .map(n -> copy.property(n, DirectiveOccurrence.INCLUDE_SPELLING).orElseThrow()).toList());
            assertEquals(List.of("src/alpha.h", "src/alpha.h", "src/beta.h", "src/Alpha.h"), inputs.stream()
                .map(n -> copy.property(n, DirectiveOccurrence.INCLUDE_SOURCE_IDENTITY).orElseThrow()).toList());
            assertEquals("tail", ((TranslationUnit) copy.root()).functions().getFirst().name());
        }
    }

    @Test
    void alternateEntryPathControlsNestedSearchNotProviderDisplayName() throws Exception {
        final var requests = new ArrayList<String>();
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(path -> {
            requests.add(path);
            return switch (path) {
                case "project/main.cpp" -> Optional.of(new StringSource("recorded/main.cpp",
                    "#include \"left/tile.h\"\n#include \"right/tile.h\"\nint tail();"));
                case "project/left/tile.h", "project/right/tile.h" -> Optional.of(new StringSource("recorded/tile.h",
                    "#include \"detail.h\"", "same-provider-resource"));
                case "project/left/detail.h" -> Optional.of(new StringSource(path, "int left();"));
                case "project/right/detail.h" -> Optional.of(new StringSource(path, "int right();"));
                default -> Optional.empty();
            };
        }).build())) {
            final var graph = parser.parsePath("project/main.cpp");
            assertEquals(List.of("project/main.cpp", "project/left/tile.h", "project/left/detail.h",
                "project/right/tile.h", "project/right/detail.h"), requests);
            assertEquals(List.of("left", "right", "tail"), ((TranslationUnit) graph.root()).functions().stream()
                .map(function -> function.name()).toList());
            final var aliases = includes(graph).stream().filter(n -> "recorded/tile.h".equals(n.resolvedIncludeName())).toList();
            assertEquals(List.of("project/left/tile.h", "project/right/tile.h"), aliases.stream()
                .map(n -> graph.property(n, DirectiveOccurrence.INCLUDE_ENTRY_PATH).orElseThrow()).toList());
            assertEquals(List.of("same-provider-resource", "same-provider-resource"), aliases.stream()
                .map(n -> graph.property(n, DirectiveOccurrence.INCLUDE_SOURCE_IDENTITY).orElseThrow()).toList());
        }
    }

    @org.junit.jupiter.api.Nested
    @Statement(corpus = "cpp/03", id = "16.2/5", title = "Mapping Header Names to Files")
    class HeaderMapping {
        @Test
        void onceSkipsAliasesButNotEqualDifferentResources() throws Exception {
            final String content = "#pragma once\nint tile_size();";
            final var provider = (SourceProvider) path -> switch (path) {
                case "common.h", "alias.h" -> Optional.of(new StringSource("common.h", content, "same"));
                case "other.h" -> Optional.of(new StringSource(path, content, "other"));
                default -> Optional.empty();
            };
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
                final var graph = parser.parse(new StringSource("main.cpp", """
                    #include "common.h"
                    #include "alias.h"
                    #include "other.h"
                    #include "missing.h"
                    """));
                final var copy = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
                assertEquals(2, ((TranslationUnit) copy.root()).functions().size());
                final var directives = copy.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                    .map(DirectiveOccurrence.class::cast).toList();
                assertEquals(1, directives.stream().filter(d ->
                    d.outcome() == DirectiveOccurrence.Outcome.INCLUDE_SKIPPED_PRAGMA_ONCE).count());
                assertEquals(1, directives.stream().filter(d ->
                    d.outcome() == DirectiveOccurrence.Outcome.INCLUDE_FAILED).count());
            }
        }

        @Test
        void supportedSingleLetterExtensionsMapDistinctExactHeaderKeys() throws Exception {
            final var names = List.of("alpha.h", "beta.h", "Alpha.h", "é.h", "é.h");
            final var keys = names.stream().map(name -> "src/" + name).toList();
            // Identical contents must not make distinct keys aliases, including case and Unicode spelling.
            final var files = new java.util.HashMap<String, String>();
            keys.forEach(key -> files.put(key, " "));
            final var backing = SourceProvider.inMemory(files);
            final var requests = new ArrayList<String>();
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(path -> {
                requests.add(path);
                return backing.read(path);
            }).build())) {
                final String input = String.join("", names.stream().map(name -> "#include \"" + name + "\"\n").toList());
                final var graph = parser.parse(new StringSource("src/main.cpp", input));
                final var copy = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
                assertEquals(keys, requests);
                assertTrue(DiagnosticCollector.collect(copy).isEmpty());
                final var includes = includes(copy);
                assertEquals(names.stream().map(name -> "\"" + name + "\"").toList(), includes.stream()
                    .map(node -> copy.property(node, DirectiveOccurrence.INCLUDE_SPELLING).orElseThrow()).toList());
                assertEquals(keys, includes.stream().map(node -> copy.property(node,
                    DirectiveOccurrence.INCLUDE_ENTRY_PATH).orElseThrow()).toList());
                assertEquals(keys, includes.stream().map(node -> copy.property(node,
                    DirectiveOccurrence.INCLUDE_SOURCE_IDENTITY).orElseThrow()).toList());
            }
        }
    }

    @Test
    void onceIsPerUnitAndInactivePragmasDoNotChangeExpansion() throws Exception {
        final var backing = SourceProvider.inMemory(Map.of(
            "active.h", "#pragma once\nint active();",
            "inactive.h", "#if 0\n#pragma once\n#pragma once extra\n#endif\nint ITEM();",
            "plain.h", "int ITEM();"));
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(backing).build())) {
            final String input = """
                #include "active.h"
                #include "active.h"
                #define ITEM inactiveFirst
                #include "inactive.h"
                #undef ITEM
                #define ITEM inactiveSecond
                #include "inactive.h"
                #undef ITEM
                #define ITEM plainFirst
                #include "plain.h"
                #undef ITEM
                #define ITEM plainSecond
                #include "plain.h"
                """;
            final var graph = parser.parseProjectUnits(List.of(
                new Parser.ProjectInput(new StringSource("one.cpp", input), TranslationUnitOptions.DEFAULT),
                new Parser.ProjectInput(new StringSource("two.cpp", input), TranslationUnitOptions.DEFAULT)));
            for (final var unit : ((Project) graph.root()).translationUnits()) {
                assertEquals(List.of("active", "inactiveFirst", "inactiveSecond", "plainFirst", "plainSecond"),
                    unit.functions().stream().map(function -> function.name()).toList());
            }
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @org.junit.jupiter.api.Nested
    @Statement(corpus = "cpp/03", id = "16.6/1", title = "The #pragma Directive")
    class PragmaDirective {
        @Test
        void unknownPragmaIsIgnoredAndMalformedOnceDoesNotSuppress() throws Exception {
            final var backing = SourceProvider.inMemory(Map.of(
                "test.h", "#pragma once extra\n#pragma vendor_hint\nint ITEM();"));
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(backing).build())) {
                final var graph = parser.parse(new StringSource("main.cpp", """
                    #define ITEM first
                    #include "test.h"
                    #undef ITEM
                    #define ITEM second
                    #include "test.h"
                    """));
                assertEquals(List.of("first", "second"), ((TranslationUnit) graph.root()).functions().stream()
                    .map(function -> function.name()).toList());
                // Presentation deduplicates the physical warning; both occurrences retain their links.
                assertEquals(List.of("preprocessing.invalidPragmaOnce"),
                    DiagnosticCollector.collect(graph).stream().map(d -> d.code()).toList());
                assertEquals(2, graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                    .map(DirectiveOccurrence.class::cast).filter(d -> "once".equals(d.pragmaName())
                        && graph.edges(d).stream().anyMatch(edge -> edge.relation() == Relation.HAS_DIAGNOSTIC)).count());
                assertEquals(2, graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                    .map(DirectiveOccurrence.class::cast).filter(d -> d.outcome() == DirectiveOccurrence.Outcome.IGNORED_PRAGMA
                        && "vendor_hint".equals(d.pragmaName()) && d.range().begin().line() == 2).count());
            }
        }
    }

    private static List<DirectiveOccurrence> includes(final Graph graph) {
        return graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance).map(DirectiveOccurrence.class::cast)
            .filter(n -> graph.property(n, DirectiveOccurrence.INCLUDE_ORDINAL).isPresent())
            .sorted(Comparator.comparingInt(n -> graph.property(n, DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow()))
            .toList();
    }
}
