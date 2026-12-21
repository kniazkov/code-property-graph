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
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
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
    @Statement(corpus = "cpp/03", id = "16.2/5", title = "Mapping Header Names to Files",
        missing = "Tests use the controlled provider mapping; the general guarantee on other provider and filesystem profiles is not verified.")
    class HeaderMapping {
        @Test
        void supportedSingleLetterExtensionsMapDistinctHeaderNames() {
            final var provider = SourceProvider.inMemory(Map.of(
                "src/alpha.h", "int alpha();", "src/beta.h", "int beta();", "src/Alpha.h", "int upper();"));
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
                final var graph = parser.parse(new StringSource("src/main.cpp", """
                    #include "alpha.h"
                    #include "beta.h"
                    #include "Alpha.h"
                    """));
                assertEquals(List.of("alpha", "beta", "upper"), ((TranslationUnit) graph.root()).functions().stream()
                    .map(function -> function.name()).toList());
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
