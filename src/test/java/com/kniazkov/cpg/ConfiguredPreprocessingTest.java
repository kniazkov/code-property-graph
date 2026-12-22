/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.parser.TranslationUnitOptions.MacroOperation;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConfiguredPreprocessingTest {
    private static final String FALLBACK = "alternate/include/tile.h";

    @Nested
    @Statement(corpus = "cpp/03", id = "16/3", title = "What Preprocessing Does")
    class WhatPreprocessingDoes {
        @Test
        void ordinaryMacroValueIsSubstitutedBeforeTheAssertArgumentIsParsed() {
            try (var parser = parser(Map.of("sdk/include/cassert", "void assert(bool);"))) {
                final var graph = parser.parse(new StringSource("src/kernel.cpp", """
                    #include <cassert>
                    #define VALUE 2
                    int main() {
                        assert(VALUE == 2);
                        return 0;
                    }
                    """), options());
                // The virtual header supplies only the declaration; the corpus checks VALUE substitution, not assert runtime.
                final var call = graph.treeNodes().stream().filter(com.kniazkov.cpg.tree.NamedCall.class::isInstance)
                    .map(com.kniazkov.cpg.tree.NamedCall.class::cast).findFirst().orElseThrow();
                assertEquals("assert", call.name());
                final var equality = assertInstanceOf(com.kniazkov.cpg.tree.EqualTo.class, call.arguments().getFirst());
                final var substituted = assertInstanceOf(com.kniazkov.cpg.tree.IntegerLiteral.class, equality.left());
                assertEquals(2, substituted.value());
                assertEquals(2, assertInstanceOf(com.kniazkov.cpg.tree.IntegerLiteral.class, equality.right()).value());
                assertTrue(graph.edges(substituted).stream().anyMatch(e ->
                    e.relation() == com.kniazkov.cpg.graph.Relation.HAS_MACRO_EXPANSION
                    && graph.property(e.node(), com.kniazkov.cpg.tree.Properties.NAME).orElse("").equals("VALUE")));
            }
        }

        @Test
        void guardedInclusionExpandsTheEffectiveDefinitionBeforeBranchSelection() throws Exception {
            try (var parser = parser(Map.of(ConfiguredPreprocessingFixture.PATH, ConfiguredPreprocessingFixture.HEADER,
                FALLBACK, ConfiguredPreprocessingFixture.HEADER.replace("TILE_SIZE 16", "TILE_SIZE 8")))) {
                final var main = new StringSource("src/kernel.cpp", ConfiguredPreprocessingFixture.MAIN);
                for (final String value : List.of("16", "8")) {
                    final var graph = parser.parse(main, options(MacroOperation.define("TILE_SIZE=" + value)));
                    checkBoth(graph, value.equals("16") ? "fast" : "slow", "<initial-macro:1>", value);
                }
                checkBoth(parser.parse(main, options()), "fast", ConfiguredPreprocessingFixture.PATH, "16");
                final var reversed = new TranslationUnitOptions(Path.of(""),
                    List.of(Path.of("alternate/include"), Path.of("sdk/include")), List.of());
                checkBoth(parser.parse(main, reversed), "slow", FALLBACK, "8");
            }
        }
    }

    @Test
    void missingGuardedHeaderPreservesKnownCallWithoutProvenMacroValue() throws Exception {
        try (var parser = parser(Map.of())) {
            checkBoth(parser.parse(new StringSource("src/kernel.cpp", ConfiguredPreprocessingFixture.MAIN), options()),
                "slow", null, null);
        }
    }

    @Test
    void orderedDefinesAndUndefinesTreatZeroAsDefined() {
        try (var parser = parser(Map.of())) {
            final var debug = new StringSource("debug.cpp", ConfiguredPreprocessingFixture.DEBUG);
            assertEquals(List.of("disabled"), ConfiguredPreprocessingFixture.functionNames(parser.parse(debug,
                options(MacroOperation.define("DEBUG=1"), MacroOperation.undefine("DEBUG")))));
            assertEquals(List.of("enabled"), ConfiguredPreprocessingFixture.functionNames(parser.parse(debug,
                options(MacroOperation.undefine("DEBUG"), MacroOperation.define("DEBUG=1")))));
            assertEquals(List.of("enabled"), ConfiguredPreprocessingFixture.functionNames(parser.parse(debug,
                options(MacroOperation.define("DEBUG=0")))));
        }
    }

    private static void checkBoth(final Graph graph, final String selected, final String origin, final String value) throws Exception {
        ConfiguredPreprocessingFixture.check(graph, selected, origin, value);
        ConfiguredPreprocessingFixture.check(GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)),
            selected, origin, value);
    }

    private static TranslationUnitOptions options(final MacroOperation... operations) {
        return new TranslationUnitOptions(Path.of(""), List.of(Path.of("sdk/include"), Path.of("alternate/include")),
            List.of(operations));
    }

    private static Parser parser(final Map<String, String> headers) {
        return new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(SourceProvider.inMemory(headers)).build());
    }
}
