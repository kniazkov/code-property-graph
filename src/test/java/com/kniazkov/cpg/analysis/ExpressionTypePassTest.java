/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class ExpressionTypePassTest {

    @Test
    void preparedReferencesAndLiteralsShareTheExistingDeclarationType() throws Exception {
        final var decl = new Declarator(null, "value");
        final var use = new Variable(null, "value");
        final var literal = new IntegerLiteral(null, 1);
        final var sum = new Addition(null, use, literal);
        final var failure = new ErrorExpression(null, "missing", List.of());
        final var syntax = new Block(null, List.of(new Declaration(null, "int", List.of(decl)),
            new ExpressionStatement(null, sum), new ExpressionStatement(null, failure)));
        final var builtin = new ComputedType(Kind.INT);
        final Graph prepared = Graph.builder().setRoot(syntax)
            .addEdge(decl, builtin, Relation.HAS_TYPE).addEdge(use, decl, Relation.REFERS_TO).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var result = GraphPassGroup.run(prepared, List.of(new ExpressionTypePass()), workers);
            assertSame(syntax, result.root());
            for (final Node node : List.of(use, literal, sum)) {
                assertSame(builtin, type(result, node).orElseThrow());
            }
            assertTrue(type(result, failure).isEmpty());
            assertTrue(type(prepared, sum).isEmpty());
        }
    }

    @Test
    void standaloneAddressPassReusesPreparedPointerAndTypesNewNestedPointerBeforeCommit() throws Exception {
        final var x = new Declarator(null, "x");
        final var p = new Declarator(null, "p");
        final var xUse = new Variable(null, "x");
        final var pUse = new Variable(null, "p");
        final var address = new AddressOf(null, xUse);
        final var nested = new AddressOf(null, pUse);
        final var dereference = new Dereference(null, nested);
        final var root = new Block(null, List.of(new Declaration(null, "int", List.of(x, p)),
            new ExpressionStatement(null, address), new ExpressionStatement(null, dereference)));
        final var scalar = new ComputedType(Kind.INT);
        final var pointer = new ComputedType(Kind.POINTER);
        final var prepared = Graph.builder().setRoot(root).addEdge(x, scalar, Relation.HAS_TYPE)
            .addEdge(p, pointer, Relation.HAS_TYPE).addEdge(pointer, scalar, Relation.TYPE_ELEMENT)
            .addEdge(xUse, x, Relation.REFERS_TO).addEdge(pUse, p, Relation.REFERS_TO).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var graph = GraphPassGroup.run(prepared, List.of(new ExpressionTypePass()), workers);
            assertSame(pointer, type(graph, address).orElseThrow());
            assertSame(pointer, type(graph, dereference).orElseThrow());
            final var created = type(graph, nested).orElseThrow();
            assertEquals(Kind.POINTER, created.kind());
            assertEquals(List.of(pointer), graph.edges(created).stream().filter(edge -> edge.relation() == Relation.TYPE_ELEMENT)
                .map(com.kniazkov.cpg.graph.Edge::node).toList());
        }
    }

    @Test
    void publicParserTypesScalarOperatorsAndValidDereference() {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(configuration)) {
            final var graph = parser.parse("""
                int f(int x, int *p) {
                    ++x;
                    x += 1;
                    return x < 3 && x > 0 ? 1 + *p : x;
                }
                """);
            assertEquals(Kind.INT, type(graph, first(graph, PreIncrement.class)).orElseThrow().kind());
            assertEquals(Kind.INT, type(graph, first(graph, AdditionAssignment.class)).orElseThrow().kind());
            assertEquals(Kind.BOOL, type(graph, first(graph, LogicalAnd.class)).orElseThrow().kind());
            assertEquals(Kind.INT, type(graph, first(graph, Conditional.class)).orElseThrow().kind());
            assertEquals(Kind.INT, type(graph, first(graph, Dereference.class)).orElseThrow().kind());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void unknownCallsDoNotHideArgumentsOrIndependentSiblingsAndOneBadDereferenceDoesNotCascade() {
        final String source = "int f() { return (1 + * *2) + missing(3 + 4) + (5 + 6); }";
        try (var normal = new Parser(Language.CPP03);
             var silent = new Parser(ParserConfiguration.builder(Language.CPP03)
                 .diagnosticLevel(DiagnosticLevel.OFF).build())) {
            final var graph = normal.parse(source);
            for (final var variant : List.of(graph, silent.parse(source))) {
                final var call = first(variant, Call.class);
                assertTrue(type(variant, call).isEmpty());
                assertTrue(variant.edges(call).isEmpty());
                assertEquals(Kind.INT, type(variant, call.arguments().getFirst()).orElseThrow().kind());
                final var sibling = variant.treeNodes().stream().filter(Addition.class::isInstance)
                    .map(Addition.class::cast).filter(node -> node.left() instanceof IntegerLiteral literal
                        && literal.value() == 5).findFirst().orElseThrow();
                assertEquals(Kind.INT, type(variant, sibling).orElseThrow().kind());
            }
            final var diagnostics = DiagnosticCollector.collect(graph);
            assertEquals(1, diagnostics.size());
            assertEquals("type.invalidDereference", diagnostics.getFirst().code());
            assertTrue(DiagnosticCollector.collect(silent.parse(source)).isEmpty());
        }
    }

    private static <T extends Node> T first(final Graph graph, final Class<T> type) {
        return graph.treeNodes().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static Optional<ComputedType> type(final Graph graph, final Node node) {
        final var typed = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
        assertTrue(typed.size() <= 1);
        return typed.stream().map(edge -> assertInstanceOf(ComputedType.class, edge.node())).findFirst();
    }
}
