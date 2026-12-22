/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.MacroOrigin;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PredefinedProfileTest {
    @Test
    void usesCpp03ProfileInConditionsAndOrdinaryExpressions() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("main.cpp", """
                #if defined(__cplusplus) && __cplusplus == 199711L && __STDC__ == 1
                int version() { return __cplusplus; }
                int same() { return 199711L; }
                #else
                #error wrong profile
                #endif
                #ifdef __STDC__
                int c() { return __STDC__; }
                #endif
                #ifdef __cplusplus
                int cpp();
                #endif
                """));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            assertEquals(List.of("version", "same", "c", "cpp"), ((TranslationUnit) graph.root()).functions()
                .stream().map(f -> f.name()).toList());
            final var literals = literals(graph);
            assertEquals(List.of(199711, 199711, 1), literals.stream().map(IntegerLiteral::value).toList());
            assertEquals("199711L", graph.property(literals.get(0), IntegerLiteral.SPELLING).orElseThrow());
            assertEquals("199711L", graph.property(literals.get(1), IntegerLiteral.SPELLING).orElseThrow());
            assertEquals("199711L", emitted(graph, expansion(graph, literals.get(0))));
            assertEquals("1", emitted(graph, expansion(graph, literals.get(2))));
            assertTrue(graph.edges(literals.get(1)).stream().noneMatch(e -> e.relation() == Relation.HAS_MACRO_EXPANSION));
        }
    }

    @Test
    void keepsProfileConstantsAndOccurrenceProvenanceAcrossHeaderAndLineMapping() throws Exception {
        final var provider = SourceProvider.inMemory(Map.of("header.h", """
            #define PROFILE __cplusplus
            #line 70 "virtual.h"
            int inHeader() { return PROFILE; }
            """));
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
            final var original = parser.parse(new StringSource("main.cpp", """
                int before() { return __cplusplus; }
                #line 30 "virtual.cpp"
                #include "header.h"
                int after() { return PROFILE; }
                """));
            for (final var graph : List.of(original, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var integers = literals(graph);
                assertEquals(List.of(199711, 199711, 199711), integers.stream().map(IntegerLiteral::value).toList());
                for (final var number : integers) {
                    assertEquals("199711L", graph.property(number, IntegerLiteral.SPELLING).orElseThrow());
                    final var outer = expansion(graph, number);
                    final var actual = named(graph, outer).equals("PROFILE")
                        ? target(graph, outer, Relation.NESTED_MACRO_EXPANSION) : outer;
                    assertEquals("__cplusplus", named(graph, actual));
                    final var literalRange = number.fragment().orElseThrow();
                    final var useRange = actual.fragment().orElseThrow();
                    assertEquals(literalRange.source().name(), useRange.source().name());
                    assertEquals(literalRange.begin(), useRange.begin());
                    assertEquals(literalRange.end(), useRange.end());
                    final var definition = target(graph, actual, Relation.HAS_MACRO_DEFINITION);
                    assertEquals("builtIn", graph.property(definition, MacroOrigin.MACRO_KIND).orElseThrow());
                    assertTrue(definition.fragment().isEmpty());
                }
                assertEquals(List.of("main.cpp:1", "header.h:3", "main.cpp:4"), integers.stream().map(number -> {
                    final var range = number.fragment().orElseThrow();
                    return range.source().name() + ":" + range.begin().line();
                }).toList());
                assertEquals(List.of("main.cpp:1", "virtual.h:70", "virtual.cpp:31"), integers.stream().map(number -> {
                    final var range = PresumedLocations.fragment(graph, number).orElseThrow();
                    return range.source().name() + ":" + range.begin().line();
                }).toList());
            }
        }
    }

    @Test
    void rejectsMalformedSuffixesWithTheSameDiagnosticForSourceAndReplacement() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("""
                #define WRONG 199711LX
                int first() { return 199711LX; }
                int second() { return WRONG; }
                int third() { return 2l; }
                int fourth() { return 42; }
                """));
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(List.of(2, 3), reports.stream().map(d -> d.fragment().orElseThrow().begin().line()).toList());
            assertTrue(reports.stream().allMatch(d -> d.code().contains("invalidInteger")));
            assertEquals(List.of(2, 42), literals(graph).stream().map(IntegerLiteral::value).toList());
        }
    }

    private static List<IntegerLiteral> literals(final Graph graph) {
        return graph.nodes().stream().filter(IntegerLiteral.class::isInstance).map(IntegerLiteral.class::cast)
            .sorted(Comparator.comparingInt(n -> n.fragment().orElseThrow().begin().line())).toList();
    }

    private static Node expansion(final Graph graph, final Node number) {
        return target(graph, number, Relation.HAS_MACRO_EXPANSION);
    }

    private static String emitted(final Graph graph, final Node expansion) {
        return named(graph, target(graph, expansion, Relation.HAS_MACRO_TOKEN));
    }

    private static Node target(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(e -> e.relation() == relation).map(e -> e.node()).findFirst().orElseThrow();
    }

    private static String named(final Graph graph, final Node node) {
        return graph.property(node, Properties.NAME).orElseThrow();
    }
}
