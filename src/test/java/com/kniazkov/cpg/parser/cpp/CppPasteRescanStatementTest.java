/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.3/3", title = "Concatenation by ##")
class CppPasteRescanStatementTest {
    @Test
    void resolvesPastedCallAndBothArgumentsAfterJson() throws Exception {
        final String source = """
            #define CAT(a,b) a ## b
            #define OBJECT 4 %:%: 2
            #define CHAIN(a,b,c) a ## b ## c
            void tile_step() {}
            int f() { CAT(tile,_step)(); return OBJECT + CHAIN(1,2,3); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance)
                    .map(NamedCall.class::cast).findFirst().orElseThrow();
                assertEquals("tile_step", call.name());
                assertTrue(graph.edges(call).stream().anyMatch(e -> e.relation() == Relation.CALLS));
                assertEquals(List.of("_step", "tile"), graph.edges(call).stream()
                    .filter(e -> e.relation() == Relation.MACRO_ARGUMENT_ORIGIN)
                    .map(e -> CppMacroArgumentCountStatementTest.text(source, e.node())).sorted().toList());
                assertEquals(List.of(42, 123), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
            }
        }
    }

    @Test
    void onePasteDiagnosticLeavesFollowingDeclaration() {
        final String source = """
            #define CAT(a,b) a ## b
            int bad() { return CAT(+,*); }
            int tail() { return 9; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var errors = DiagnosticCollector.collect(graph);
            assertEquals(List.of("preprocessing.invalidTokenPaste"), errors.stream().map(e -> e.code()).toList());
            assertEquals(List.of(9), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
        }
    }
    @Test
    void generatedPastePreservesEachOperandAndLaterCodeAfterJson() throws Exception {
        final String source = """
            #define N 16
            #define CAT(a,b) a ## b
            #define XCAT(a,b) CAT(a,b)
            void tile_step() {}
            int f() { CAT(tile,_step)(); return XCAT(1,N) + XCAT(2,N); }
            int bad() { return XCAT(+,*); }
            int tail() { return 9; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                assertEquals(List.of("preprocessing.invalidTokenPaste"),
                    DiagnosticCollector.collect(graph).stream().map(e -> e.code()).toList());
                final var integers = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).toList();
                assertEquals(List.of(9, 116, 216), integers.stream().map(IntegerLiteral::value).sorted().toList());
                final var value = integers.stream().filter(n -> n.value() == 116).findFirst().orElseThrow();
                final var wrapper = CppFunctionMacroExpansionStatementTest.only(graph, value, Relation.HAS_MACRO_EXPANSION);
                final var inner = graph.edges(wrapper).stream().filter(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)
                    .map(e -> e.node()).filter(n -> graph.property(n, com.kniazkov.cpg.tree.Properties.NAME)
                        .orElseThrow().equals("CAT")).findFirst().orElseThrow();
                final var invocation = CppFunctionMacroExpansionStatementTest.only(graph, inner, Relation.HAS_MACRO_INVOCATION);
                final var operands = graph.edges(invocation).stream().filter(e -> e.relation() == Relation.HAS_MACRO_ARGUMENT)
                    .map(e -> e.node()).toList();
                assertEquals(List.of("1", "16"), operands.stream().map(n -> graph.property(n,
                    com.kniazkov.cpg.tree.Properties.NAME).orElseThrow()).sorted().toList());
                final var written = operands.stream().map(n -> CppFunctionMacroExpansionStatementTest.only(graph, n,
                    Relation.HAS_MACRO_TOKEN)).map(n ->
                    CppFunctionMacroExpansionStatementTest.only(graph, n, Relation.MACRO_ARGUMENT_ORIGIN))
                    .map(n -> CppMacroArgumentCountStatementTest.text(source, n)).sorted().toList();
                assertEquals(List.of("1", "N"), written);
                final var pasted = CppFunctionMacroExpansionStatementTest.only(graph, inner, Relation.HAS_MACRO_TOKEN);
                assertEquals(List.of("1", "16"), graph.edges(pasted).stream()
                    .filter(e -> e.relation() == Relation.MACRO_TOKEN_ORIGIN)
                    .map(e -> CppMacroArgumentCountStatementTest.text(source, e.node())).sorted().toList());
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).findFirst().orElseThrow();
                assertTrue(graph.edges(call).stream().anyMatch(e -> e.relation() == Relation.CALLS));
            }
        }
    }
    @Test
    void mixedGeneratedPasteUsesExactInputOperandsAndRescansTheResult() throws Exception {
        final String source = """
            #define N 4
            #define A 16
            #define pN A
            #define MIX(x,y) x + p ## y
            #define GENERATED MIX(N,N)
            #define FUSE(x,y,z) x + 1 ## y ## z
            #define CHAINED FUSE(N,2,3)
            #define BROKEN MIX(N,+)
            int f() { return GENERATED + CHAINED; }
            int bad() { return BROKEN; }
            int tail() { return 9; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse(source);
            final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(parsed));
            for (final var graph : List.of(parsed, restored)) {
                assertEquals(List.of("preprocessing.invalidTokenPaste"),
                    DiagnosticCollector.collect(graph).stream().map(e -> e.code()).toList());
                assertEquals(List.of(4, 4, 9, 16, 123), graph.treeNodes().stream()
                    .filter(IntegerLiteral.class::isInstance).map(IntegerLiteral.class::cast)
                    .map(IntegerLiteral::value).sorted().toList());
                final var token = graph.nodes().stream()
                    .filter(com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroToken.class::isInstance)
                    .filter(n -> graph.property(n, com.kniazkov.cpg.tree.Properties.NAME).orElseThrow().equals("123"))
                    .findFirst().orElseThrow();
                final var origins = graph.edges(token).stream().filter(e -> e.relation() == Relation.MACRO_TOKEN_ORIGIN)
                    .map(e -> CppMacroArgumentCountStatementTest.text(source, e.node())).toList();
                assertTrue(origins.containsAll(List.of("1", "2", "3")), origins.toString());
            }
        }
    }

}
