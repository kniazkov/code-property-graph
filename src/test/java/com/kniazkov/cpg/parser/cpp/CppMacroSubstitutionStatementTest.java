/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.PendingMacroExpression;
import com.kniazkov.cpg.tree.cpp.MacroInvocation;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroToken;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.1/1", title = "Argument Substitution", missing = {
    "Check parameters excluded from ordinary substitution by # or ##."
})
class CppMacroSubstitutionStatementTest {
    @Test
    void prescansUsedArgumentsAndKeepsAdjacentInvocationsIndependent() {
        final String source = """
            #define N 4
            #define COMBINE(x,y,unused) ((x) * (y))
            int ignored() { return 2; }
            int f(int COMBINE) {
                return COMBINE(N + 1, 7, ignored()) + COMBINE(8, N, ignored()) + COMBINE;
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            final var literals = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast)
                .filter(node -> graph.edges(node).stream().anyMatch(edge -> edge.relation() == Relation.MACRO_ARGUMENT_ORIGIN))
                .toList();
            assertEquals(List.of(1, 4, 4, 7, 8), literals.stream().map(IntegerLiteral::value).sorted().toList());
            final var origins = literals.stream().map(node ->
                CppFunctionMacroExpansionStatementTest.only(graph, node, Relation.MACRO_ARGUMENT_ORIGIN)
                    .fragment().orElseThrow()).toList();
            final int first = source.indexOf("N + 1");
            final int second = source.indexOf("8, N") + 3;
            assertEquals(List.of(first, first, first + 7, second - 3, second),
                origins.stream().map(range -> range.begin().offset()).sorted().toList());
            assertEquals(2, CppMacroArgumentCountStatementTest.calls(graph).size());
            assertTrue(graph.treeNodes().stream().noneMatch(NamedCall.class::isInstance));
            assertTrue(graph.treeNodes().stream().anyMatch(node -> node instanceof Variable variable
                && variable.name().equals("COMBINE")));
        }
    }
    @Test
    void prescansNestedWrittenInvocationWithoutInventingAResolvedCall() {
        final String source = """
            int INNER(int value);
            #define INNER(x) (x)
            #define OUTER(x) (x)
            int f() { return OUTER(INNER(4)); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertTrue(graph.treeNodes().stream().anyMatch(node -> node instanceof IntegerLiteral value && value.value() == 4));
            assertTrue(graph.treeNodes().stream().noneMatch(NamedCall.class::isInstance));
        }
    }
    @Test
    void prescansCompleteGeneratedInvocationsInEitherTokenStream() throws Exception {
        final String source = """
            #define N 4
            #define PLAIN(x) x
            #define DIRECT PLAIN(N)
            #define WRAP(x) (x)
            #define PAIR(x,y) x + y
            #define WIDE PAIR((N), 7)
            #define FIRST() PLAIN
            #define GENERATED_TAIL FIRST()
            int direct() { return DIRECT; }
            int nested() { return WRAP(DIRECT); }
            int wide() { return WIDE; }
            int tail() { return GENERATED_TAIL(8); }
            int sameNamePrescan() { return PLAIN(DIRECT); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse(source);
            for (final var graph : List.of(parsed, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(parsed)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of("direct", "nested", "wide", "tail", "sameNamePrescan"), functions.stream().map(f -> f.name()).toList());
                assertEquals(List.of(4, 4, 4, 4, 7, 8), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
                assertTrue(graph.treeNodes().stream().noneMatch(NamedCall.class::isInstance));
                assertTrue(graph.treeNodes().stream().noneMatch(PendingMacroExpression.class::isInstance));
                final var calls = graph.nodes().stream().filter(MacroInvocation.class::isInstance)
                    .map(MacroInvocation.class::cast).filter(call -> call.name().equals("PLAIN")).toList();
                assertEquals(5, calls.size());
                final var raw = calls.stream().flatMap(call -> graph.edges(call).stream())
                    .filter(edge -> edge.relation() == Relation.HAS_MACRO_ARGUMENT).map(edge -> (MacroToken) edge.node())
                    .filter(arg -> graph.property(arg, com.kniazkov.cpg.tree.Properties.NAME).orElseThrow().equals("N")).toList();
                assertEquals(3, raw.size());
                for (final var arg : raw) {
                    final var token = (MacroToken) CppFunctionMacroExpansionStatementTest.only(graph, arg, Relation.HAS_MACRO_TOKEN);
                    assertEquals("N", graph.property(token, com.kniazkov.cpg.tree.Properties.NAME).orElseThrow());
                    final var written = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                    assertEquals(3, written.fragment().orElseThrow().begin().line());
                }
                assertTrue(graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroExpansion.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroExpansion.class::cast).anyMatch(expansion -> graph.property(expansion, com.kniazkov.cpg.tree.Properties.NAME).orElseThrow().equals("N")));
            }
        }
    }

    @Test
    void boundsMalformedAndNestedGeneratedArguments() {
        final int depth = 64;
        final String source = """
            #define ID(x) x
            #define BAD ID(1, 2)
            #define OPEN ID(1
            int malformed() { return BAD; }
            int unfinished() { return OPEN; }
            """ + "#define DEEP " + "ID(".repeat(depth) + "9" + ")".repeat(depth)
            + "\nint restored() { return DEEP; }\n#define BROAD " + "ID(3) + ".repeat(31) + "ID(3)"
            + "\nint broad() { return BROAD; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of("malformed", "unfinished", "restored", "broad"),
                ((TranslationUnit) graph.root()).functions().stream().map(f -> f.name()).toList());
            assertEquals(List.of("preprocessing.macroArgumentCount", "preprocessing.unterminatedMacroInvocation"),
                DiagnosticCollector.collect(graph).stream().map(report -> report.code()).toList());
            final var numbers = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList();
            assertEquals(33, numbers.size());
            assertEquals(32, numbers.stream().filter(value -> value == 3).count());
            assertTrue(numbers.contains(9));
        }
    }

}
