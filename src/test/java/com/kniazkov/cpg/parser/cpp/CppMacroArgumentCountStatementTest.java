/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.MacroInvocation;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/4", title = "Invocation Argument Count")
class CppMacroArgumentCountStatementTest {
    @Test
    void twoWrittenArgumentsAndClosingParenthesisProduceTheValidOrdinaryExpression() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse("""
                #define ADD(a, b) ((a) + (b))
                int value() { return ADD(1, 2); }
                """));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            assertEquals(List.of(1, 2), DirectiveLifecycleChecks.binaryValues(
                DirectiveLifecycleChecks.expression(graph, "value"), com.kniazkov.cpg.tree.Addition.class));
            final var call = calls(graph).getFirst();
            assertEquals(2, call.expected());
            assertEquals(2, call.actual());
            assertEquals("collected", call.status());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, call, Relation.HAS_MACRO_CLOSING).size());
        }
    }

    @Test
    void recoversWrittenArgumentsWithNameLinksAndOnePreprocessingError() throws Exception {
        final String source = "#define LOAD(x) 1\nint f(int a, int b) { return LOAD(a, b); }\nint tail() { return 9; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of("f", "tail"), functions.stream().map(Function::name).toList());
                final var node = assertInstanceOf(ErrorExpression.class,
                    ((Return) functions.getFirst().body().statements().getFirst()).expression().orElseThrow());
                assertEquals("LOAD(a, b)", text(source, node));
                final var children = node.children("recoveredArgument");
                assertEquals(List.of("a", "b"), children.stream().map(child -> text(source, child)).toList());
                for (int index = 0; index < children.size(); index++) {
                    final int argument = index;
                    assertEquals(functions.getFirst().parameters().get(index), graph.edges(children.get(index)).stream()
                        .filter(edge -> edge.relation() == Relation.REFERS_TO)
                        .findFirst().orElseThrow(() -> new AssertionError("Unresolved child " + argument)).node());
                }
                final var diagnostic = DiagnosticCollector.collect(graph);
                assertEquals(1, diagnostic.size());
                assertEquals(Diagnostic.Phase.PREPROCESSING, diagnostic.getFirst().phase());
                assertEquals(List.of("LOAD", "1", "2"), diagnostic.getFirst().parameters());
            }
        }
    }

    @Test
    void recoversAtSemicolonAndDoesNotLoseTheFollowingDirectiveOrFunction() {
        final String text = "#define F(x) 1\nint f() { return F(2; }\n#define NEXT 9\n"
            + "int tail() { return NEXT; }\nint last() { return F(3; }";
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(text);
            assertEquals(List.of("f", "tail", "last"), ((TranslationUnit) graph.root()).functions().stream()
                .map(Function::name).toList());
            assertEquals(List.of("unterminatedMacroInvocation", "unterminatedMacroInvocation"),
                calls(graph).stream().map(MacroInvocation::status).toList());
        }
    }

    @Test
    void malformedNeighborDoesNotEraseARecoveredArgumentOrInventAFunctionCall() {
        final String source = "int LOAD(int a, int b);\n#define LOAD(x) 1\n"
            + "int f(int a) { return LOAD(a, +); }\nint tail() { return 9; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var functions = ((TranslationUnit) graph.root()).functions();
            final var error = assertInstanceOf(ErrorExpression.class,
                ((Return) functions.get(1).body().statements().getFirst()).expression().orElseThrow());
            assertEquals(List.of("a"), error.children("recoveredArgument").stream()
                .map(child -> text(source, child)).toList());
            assertEquals("tail", functions.getLast().name());
            assertTrue(graph.nodes().stream().noneMatch(node -> graph.edges(node).stream()
                .anyMatch(edge -> edge.relation() == Relation.CALLS && edge.node() == functions.getFirst())));
        }
    }

    @Test
    void recoveredIncrementIsNotExecutedByAnalysis() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("#define F(x) 1\nint f(int a, int b) { return F(++a, b); }");
            final var function = ((TranslationUnit) graph.root()).functions().getFirst();
            final var error = assertInstanceOf(ErrorExpression.class,
                ((Return) function.body().statements().getFirst()).expression().orElseThrow());
            final var increment = assertInstanceOf(com.kniazkov.cpg.tree.PreIncrement.class,
                error.children("recoveredArgument").getFirst());
            assertTrue(graph.edges(increment).stream().noneMatch(edge -> edge.relation() == Relation.DFG_WRITE
                || edge.relation() == Relation.CFG_NEXT));
        }
    }

    static List<MacroInvocation> calls(final Graph graph) {
        return graph.edges(graph.root()).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_INVOCATION)
            .map(edge -> (MacroInvocation) edge.node())
            .sorted(Comparator.comparingInt(item -> item.range().begin().offset())).toList();
    }

    static String text(final String source, final Node node) {
        final var range = node.fragment().orElseThrow();
        return source.substring(range.begin().offset(), range.end().offset());
    }
}
