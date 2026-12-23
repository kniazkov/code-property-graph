/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroExpansion;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.4/2", title = "Self-Reference During Rescanning")
class CppMacroSuppressionStatementTest {
    @Test
    void suppressedTokenDoesNotReviveButIndependentInvocationStillExpands() {
        final String source = """
            int F(int value);
            #define F(x) x
            #define SELF SELF
            #define A B
            #define B A
            int first() { return F(F)(2); }
            int later() { return F(3); }
            int g(int SELF, int A) { return SELF + A; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).toList();
            assertEquals(1, calls.size());
            assertEquals("F", ((NamedCall) calls.getFirst()).name());
            assertTrue(graph.edges(calls.getFirst()).stream().anyMatch(edge -> edge.relation() == Relation.CALLS));
            final var names = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast).toList();
            assertEquals(List.of("A", "SELF"), names.stream().map(Variable::name).sorted().toList());
            assertTrue(names.stream().allMatch(node -> graph.edges(node).stream().anyMatch(e -> e.relation() == Relation.REFERS_TO)));
            assertTrue(graph.treeNodes().stream().anyMatch(n -> n instanceof IntegerLiteral literal && literal.value() == 3));
        }
    }


    @Test
    void whollyGeneratedSuppressionSurvivesTransferAndWrittenSuffixAfterJson() throws Exception {
        final String source = """
            int recur(int x);
            int F(int x);
            #define recur(x) recur(x)
            #define USE recur(7)
            #define F(x) x
            #define ALIAS F(F)
            #define PASS(x) x
            #define TRANSFER PASS(ALIAS)
            #define ALL PASS(F(F))(4)
            #define BARE PASS(F)
            int first() { return USE; }
            int second() { return recur(8); }
            int third() { return ALIAS(2); }
            int fourth() { return TRANSFER(3); }
            int fifth() { return ALL; }
            int sixth() { return BARE(5); }
            int seventh() { return ALIAS(6) + F(9); }
            int eighth() { return F(10); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of("recur", "F", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth"),
                    functions.stream().map(Function::name).toList());
                assertCall(graph, returned(functions.get(2)), functions.getFirst(), 7, "USE", "recur");
                assertCall(graph, returned(functions.get(3)), functions.getFirst(), 8, "recur");
                assertCall(graph, returned(functions.get(4)), functions.get(1), 2, "ALIAS", "F");
                assertCall(graph, returned(functions.get(5)), functions.get(1), 3, "TRANSFER", "PASS", "ALIAS", "F");
                assertCall(graph, returned(functions.get(6)), functions.get(1), 4, "ALL", "PASS", "F");
                final var fresh = assertInstanceOf(IntegerLiteral.class, returned(functions.get(7)));
                assertEquals(5, fresh.value());
                assertChain(graph, fresh, "BARE", "PASS", "F");
                final var adjacent = assertInstanceOf(Addition.class, returned(functions.get(8)));
                assertCall(graph, adjacent.left(), functions.get(1), 6, "ALIAS", "F");
                assertEquals(9, assertInstanceOf(IntegerLiteral.class, adjacent.right()).value());
                assertChain(graph, adjacent.right(), "F");
                final var later = assertInstanceOf(IntegerLiteral.class, returned(functions.get(9)));
                assertEquals(10, later.value());
                assertChain(graph, later, "F");
                assertEquals(6, graph.treeNodes().stream().filter(NamedCall.class::isInstance).count());
                final var expansions = graph.nodes().stream().filter(MacroExpansion.class::isInstance).toList();
                assertEquals(19, expansions.size());
                assertEquals(7, expansions.stream().filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("F")).count());
                assertEquals(2, expansions.stream().filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("recur")).count());
            }
        }
        final var expanded = CppPreprocessor.scan(new StringSource(source)).expansions();
        // The bit is on the emitted occurrence, not the macro table or the spelling.
        for (final int line : List.of(11, 12, 13, 14, 15, 17)) {
            final var expansion = expanded.stream().filter(item -> item.invocation().begin().line() == line)
                .findFirst().orElseThrow();
            final var token = expansion.emissions().getFirst();
            assertEquals(line <= 12 ? "recur" : "F", token.spelling());
            assertTrue(token.unavailable());
        }
        final var fresh = expanded.stream().filter(item -> item.invocation().begin().line() == 16).findFirst().orElseThrow();
        assertEquals("5", fresh.emissions().getFirst().spelling());
    }

    @Test
    void blockedAndFreshOccurrencesCanShareOneGeneratedQueue() throws Exception {
        final String source = """
            int F(int x);
            #define F(x) x
            #define BOTH F(F)(2) + F(3)
            int first() { return BOTH; }
            int later() { return F(4); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var functions = ((TranslationUnit) graph.root()).functions();
                final var expression = assertInstanceOf(Addition.class, returned(functions.get(1)));
                final var call = assertInstanceOf(NamedCall.class, expression.left());
                assertEquals("F", call.name());
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, call.arguments().getFirst()).value());
                assertSame(functions.getFirst(), only(graph, call, Relation.CALLS));
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, expression.right()).value());
                assertEquals(4, assertInstanceOf(IntegerLiteral.class, returned(functions.getLast())).value());
                final var root = only(graph, expression, Relation.HAS_MACRO_EXPANSION);
                assertEquals("BOTH", graph.property(root, Properties.NAME).orElseThrow());
                final var siblings = graph.edges(root).stream().filter(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)
                    .map(e -> e.node()).toList();
                assertEquals(2, siblings.size());
                assertTrue(siblings.stream().allMatch(node -> graph.property(node, Properties.NAME).orElseThrow().equals("F")
                    && graph.edges(node).stream().noneMatch(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)));
                // Exactly one sibling emits the unavailable F name; the other remains a normal numeric substitution.
                assertEquals(List.of("3", "F"), siblings.stream().map(node -> graph.property(
                    only(graph, node, Relation.HAS_MACRO_TOKEN), Properties.NAME).orElseThrow()).sorted().toList());
            }
        }
    }

    private static void assertCall(final Graph graph, final Expression expression, final Function target,
                                   final int argument, final String... expected) {
        final var call = assertInstanceOf(NamedCall.class, expression);
        assertEquals(target.name(), call.name());
        assertEquals(argument, assertInstanceOf(IntegerLiteral.class, call.arguments().getFirst()).value());
        assertSame(target, only(graph, call, Relation.CALLS));
        final var leaf = assertChain(graph, call, expected);
        final var emitted = graph.edges(leaf).stream().filter(e -> e.relation() == Relation.HAS_MACRO_TOKEN)
            .map(e -> e.node()).filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals(target.name()))
            .findFirst().orElseThrow();
        // The actual emitted call name must point to the written replacement/argument token.
        final var origin = graph.edges(emitted).stream().filter(e -> e.relation() == Relation.MACRO_TOKEN_ORIGIN)
            .map(e -> e.node()).filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals(target.name()))
            .findFirst().orElseThrow();
        final int expectedLine = switch (expected[0]) {
            case "USE", "recur" -> 3;
            case "ALL" -> 9;
            default -> 6;
        };
        assertEquals(expectedLine, origin.fragment().orElseThrow().begin().line());
        assertEquals(target.name().length(), origin.fragment().orElseThrow().end().offset()
            - origin.fragment().orElseThrow().begin().offset());
    }

    private static Node assertChain(final Graph graph, final Node syntax, final String... expected) {
        Node item = only(graph, syntax, Relation.HAS_MACRO_EXPANSION);
        for (int index = 0; index < expected.length; index++) {
            assertEquals(expected[index], graph.property(item, Properties.NAME).orElseThrow());
            assertEquals(expected[index], graph.property(only(graph, item, Relation.HAS_MACRO_DEFINITION),
                Properties.NAME).orElseThrow());
            if (index + 1 < expected.length) {
                item = only(graph, item, Relation.NESTED_MACRO_EXPANSION);
            }
        }
        assertTrue(graph.edges(item).stream().noneMatch(edge -> edge.relation() == Relation.NESTED_MACRO_EXPANSION));
        return item;
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        return CppFunctionMacroExpansionStatementTest.only(graph, node, relation);
    }

    private static Expression returned(final Function function) {
        return assertInstanceOf(Return.class, function.body().statements().getFirst()).expression().orElseThrow();
    }
}
