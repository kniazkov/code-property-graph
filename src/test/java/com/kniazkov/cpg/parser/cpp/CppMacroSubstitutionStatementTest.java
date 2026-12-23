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

@Statement(corpus = "cpp/03", id = "16.3.1/1", title = "Argument Substitution")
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

    @Test
    void usesRawAndExpandedViewsOfTheSameGeneratedArgumentAfterJson() throws Exception {
        final String source = """
            #define ARG 4
            #define pARG 16
            #define p4 99
            #define MIX(x) x + p ## x
            #define GENERATED MIX(ARG)
            #define WRAP(x) (x)
            #define BOTH(x) #x, x
            #define PAIR BOTH(ARG)
            #define MIX2(x,y) x + 1 ## y
            #define FORMED MIX2(ARG,6)
            #define XSTR(x) STR(x)
            #define STR(x) #x
            #define CAT(a,b) a ## b
            #define XCAT(a,b) CAT(a,b)
            int direct() { return GENERATED; }
            int nested() { return WRAP(GENERATED); }
            int formed() { return FORMED; }
            int use(const char *, int);
            int strings() { return use(PAIR); }
            const char* str() { return STR(ARG); }
            const char* xstr() { return XSTR(ARG); }
            int cat() { return CAT(p,ARG); }
            int xcat() { return XCAT(p,ARG); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse(source);
            for (final var graph : List.of(parsed, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(parsed)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var numbers = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList();
                assertEquals(List.of(4, 4, 4, 4, 16, 16, 16, 16, 99), numbers);
                assertEquals(List.of("4", "ARG", "ARG"), graph.treeNodes().stream()
                    .filter(com.kniazkov.cpg.tree.StringLiteral.class::isInstance)
                    .map(com.kniazkov.cpg.tree.StringLiteral.class::cast)
                    .map(com.kniazkov.cpg.tree.StringLiteral::value).sorted().toList());
                final var expansions = graph.nodes().stream()
                    .filter(com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroExpansion.class::isInstance)
                    .toList();
                final var mixes = expansions.stream().filter(n -> graph.property(n,
                    com.kniazkov.cpg.tree.Properties.NAME).orElseThrow().equals("MIX")).toList();
                assertEquals(2, mixes.size());
                for (final var mix : mixes) {
                    final var ordinary = graph.edges(mix).stream().filter(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)
                        .map(e -> e.node()).filter(n -> graph.property(n, com.kniazkov.cpg.tree.Properties.NAME)
                            .orElseThrow().equals("ARG")).findFirst().orElseThrow();
                    final var pasted = graph.edges(mix).stream().filter(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)
                        .map(e -> e.node()).filter(n -> graph.property(n, com.kniazkov.cpg.tree.Properties.NAME)
                            .orElseThrow().equals("pARG")).findFirst().orElseThrow();
                    final var only = CppFunctionMacroExpansionStatementTest.only(graph, ordinary, Relation.HAS_MACRO_TOKEN);
                    assertEquals("4", graph.property(only, com.kniazkov.cpg.tree.Properties.NAME).orElseThrow());
                    final var ordinaryDefinition = CppFunctionMacroExpansionStatementTest.only(graph, ordinary, Relation.HAS_MACRO_DEFINITION);
                    assertEquals("#define ARG 4", CppMacroArgumentCountStatementTest.text(source, ordinaryDefinition));
                    final var argument = graph.edges(only).stream()
                        .filter(e -> e.relation() == Relation.MACRO_ARGUMENT_ORIGIN).map(e -> e.node())
                        .filter(n -> graph.property(n, com.kniazkov.cpg.tree.Properties.NAME).orElseThrow().equals("ARG"))
                        .findFirst().orElseThrow(); // Outer WRAP can also be an argument origin.
                    final var argumentToken = CppFunctionMacroExpansionStatementTest.only(graph, argument, Relation.HAS_MACRO_TOKEN);
                    final var argumentOrigin = CppFunctionMacroExpansionStatementTest.only(graph, argumentToken,
                        Relation.MACRO_TOKEN_ORIGIN);
                    assertEquals("ARG", CppMacroArgumentCountStatementTest.text(source, argumentOrigin));
                    assertEquals(5, argumentOrigin.fragment().orElseThrow().begin().line());
                    final var result = CppFunctionMacroExpansionStatementTest.only(graph, pasted, Relation.HAS_MACRO_TOKEN);
                    assertEquals("16", graph.property(result, com.kniazkov.cpg.tree.Properties.NAME).orElseThrow());
                    final var origins = graph.edges(result).stream().filter(e -> e.relation() == Relation.MACRO_TOKEN_ORIGIN)
                        .map(e -> CppMacroArgumentCountStatementTest.text(source, e.node())).toList();
                    assertTrue(origins.containsAll(List.of("p", "ARG", "16")), origins.toString());
                    final var definition = CppFunctionMacroExpansionStatementTest.only(graph, pasted, Relation.HAS_MACRO_DEFINITION);
                    assertEquals("#define pARG 16", CppMacroArgumentCountStatementTest.text(source, definition));
                }
                final var mix2 = expansions.stream().filter(n -> graph.property(n,
                    com.kniazkov.cpg.tree.Properties.NAME).orElseThrow().equals("MIX2")).findFirst().orElseThrow();
                final var merged = graph.edges(mix2).stream().filter(e -> e.relation() == Relation.HAS_MACRO_TOKEN)
                    .map(e -> e.node()).filter(n -> graph.property(n, com.kniazkov.cpg.tree.Properties.NAME)
                        .orElseThrow().equals("16")).findFirst().orElseThrow();
                final var operands = graph.edges(merged).stream().filter(e -> e.relation() == Relation.MACRO_TOKEN_ORIGIN)
                    .map(e -> e.node()).toList();
                assertEquals(List.of("1", "6"), operands.stream()
                    .map(n -> CppMacroArgumentCountStatementTest.text(source, n)).sorted().toList());
                assertEquals(List.of(9, 10), operands.stream()
                    .map(n -> n.fragment().orElseThrow().begin().line()).sorted().toList());
                final var both = expansions.stream().filter(n -> graph.property(n,
                    com.kniazkov.cpg.tree.Properties.NAME).orElseThrow().equals("BOTH")).findFirst().orElseThrow();
                final var string = graph.edges(both).stream().filter(e -> e.relation() == Relation.HAS_MACRO_TOKEN)
                    .map(e -> e.node()).filter(n -> graph.property(n, com.kniazkov.cpg.tree.Properties.NAME)
                        .orElseThrow().equals("\"ARG\"")).findFirst().orElseThrow();
                final var raw = CppFunctionMacroExpansionStatementTest.only(graph, string, Relation.MACRO_ARGUMENT_ORIGIN);
                assertEquals("ARG", graph.property(raw, com.kniazkov.cpg.tree.Properties.NAME).orElseThrow());
                final var written = CppFunctionMacroExpansionStatementTest.only(graph,
                    CppFunctionMacroExpansionStatementTest.only(graph, raw, Relation.HAS_MACRO_TOKEN),
                    Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("ARG", CppMacroArgumentCountStatementTest.text(source, written));
                assertEquals(8, written.fragment().orElseThrow().begin().line());
            }
        }
    }

    @Test
    void mixedGeneratedArgumentsRemainBoundedAcrossDeepAndWideInvocations() {
        final String source = "#define ARG 4\n#define pARG 16\n#define MIX(x,y) x + p ## y\n"
            + "#define DEEP " + "MIX(".repeat(48) + "ARG" + ",ARG)".repeat(48)
            + "\n#define BROAD " + "MIX(ARG,ARG) + ".repeat(31) + "MIX(ARG,ARG)"
            + "\nint deep() { return DEEP; }\nint broad() { return BROAD; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            final var numbers = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList();
            assertEquals(33, numbers.stream().filter(value -> value == 4).count());
            assertEquals(80, numbers.stream().filter(value -> value == 16).count());
            assertEquals(113, numbers.size());
        }
    }

}
