/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.GraphPassGroup;
import com.kniazkov.cpg.analysis.Pass;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Diagnostic.Phase;
import com.kniazkov.cpg.tree.Diagnostic.Severity;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class DiagnosticTest {

    @Test
    void targetOnlyErrorAndWarningKeepTheirRangesAndLeaveTheTreeUnchanged() throws Exception {
        final var file = new StringSource("example.cpp", "  *42\r\n");
        final var operand = new IntegerLiteral(file.fragment(3, 5), 42);
        final var expression = new Dereference(file.fragment(2, 5), operand);
        final var error = new Diagnostic(file.fragment(3, 5), Phase.SEMANTIC, Severity.ERROR,
            "type.invalidDereference", List.of("int", "pointer"));
        final var warning = new Diagnostic(file.fragment(2, 2), Phase.SEMANTIC, Severity.WARNING,
            "analysis.unsupportedConstruct", List.of("dereference"));
        final Graph plain = Graph.builder().setRoot(expression).create();
        final Graph annotated = Graph.builder().setRoot(expression)
            .addEdge(expression, error, Relation.HAS_DIAGNOSTIC)
            .addEdge(expression, warning, Relation.HAS_DIAGNOSTIC).create();

        assertSame(expression, annotated.root());
        assertSame(operand, annotated.root().children(Identifiers.OPERAND).getFirst());
        assertEquals(plain.treeNodes(), annotated.treeNodes());
        final String json = GraphSerializer.serialize(annotated);
        final Graph restored = GraphDeserializer.deserializeOrThrow(json);
        final Graph restoredTree = Graph.builder().setRoot(restored.root()).create();
        assertEquals(GraphSerializer.serialize(plain), GraphSerializer.serialize(restoredTree));

        for (final Graph graph : List.of(annotated, restored)) {
            final var root = assertInstanceOf(Dereference.class, graph.root());
            final var restoredOperand = assertInstanceOf(IntegerLiteral.class,
                root.children(Identifiers.OPERAND).getFirst());
            assertSame(root, graph.parent(restoredOperand).orElseThrow());
            assertEquals(2, graph.treeNodes().size());
            assertEquals(4, graph.nodes().size());
            assertTrue(graph.incoming(root, Relation.HAS_DIAGNOSTIC).isEmpty());

            final Set<Edge> edges = graph.edges(root);
            assertEquals(2, edges.size());
            assertEquals(Set.of(Severity.ERROR, Severity.WARNING), edges.stream().map(Edge::node)
                .map(Diagnostic.class::cast).map(Diagnostic::severity).collect(Collectors.toSet()));
            for (final Edge edge : edges) {
                assertEquals(Relation.HAS_DIAGNOSTIC, edge.relation());
                final var diagnostic = assertInstanceOf(Diagnostic.class, edge.node());
                assertFalse(graph.treeNodes().contains(diagnostic));
                assertTrue(graph.parent(diagnostic).isEmpty());
                assertTrue(graph.edges(diagnostic).isEmpty());
                assertEquals(Set.of(root), graph.incoming(diagnostic, Relation.HAS_DIAGNOSTIC));
                final Diagnostic expected = diagnostic.severity() == Severity.ERROR ? error : warning;
                assertEquals(expected.phase(), diagnostic.phase());
                assertEquals(expected.severity(), diagnostic.severity());
                assertEquals(expected.code(), diagnostic.code());
                assertEquals(expected.parameters(), diagnostic.parameters());
                assertEquals(Optional.of(expected.code()), diagnostic.property(Properties.ERROR_CODE));
                assertRange(expected.fragment().orElseThrow(), diagnostic.fragment().orElseThrow());
            }
        }
    }

    @Test
    void passWritersAttachSeparateDiagnosticsAndPreserveDeclaredPassOrder() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        try (var parser = new Parser(configuration); var workers = Executors.newFixedThreadPool(2)) {
            final Graph input = parser.parse(new StringSource("pass.cpp", "int f() { return *42; }"));
            final Node anchor = input.treeNodes().stream().filter(Dereference.class::isInstance)
                .findFirst().orElseThrow();
            final Fragment range = anchor.fragment().orElseThrow();
            final List<Pass> passes = List.of(
                (graph, writer) -> writer.addDiagnostic(anchor, new Diagnostic(range,
                    Phase.SEMANTIC, Severity.ERROR, "type.invalidDereference", List.of("int"))),
                (graph, writer) -> writer.addDiagnostic(anchor, new Diagnostic(range,
                    Phase.SEMANTIC, Severity.WARNING, "analysis.unsupportedConstruct", List.of("dereference")))
            );
            final Graph withDiagnostics = GraphPassGroup.run(input, passes, workers);
            assertSame(input.root(), withDiagnostics.root());
            assertEquals(input.treeNodes(), withDiagnostics.treeNodes());
            assertTrue(input.edges(anchor).isEmpty());
            assertEquals(2, withDiagnostics.edges(anchor).size());
            assertEquals(List.of("type.invalidDereference", "analysis.unsupportedConstruct"),
                withDiagnostics.nodes().stream().filter(Diagnostic.class::isInstance).map(Diagnostic.class::cast)
                    .map(Diagnostic::code).toList());
            assertEquals(GraphSerializer.serialize(withDiagnostics),
                GraphSerializer.serialize(GraphPassGroup.run(input, passes, workers)));
        }
    }

    @Test
    void syntaxErrorsTypeErrorsAndUnimplementedAnalysisHaveIndependentCodes() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        try (var parser = new Parser(configuration); var workers = Executors.newSingleThreadExecutor()) {
            final Graph parsed = parser.parse("int f() { 1 + ; return *42; }");
            final var error = parsed.treeNodes().stream().filter(ErrorExpression.class::isInstance)
                .map(ErrorExpression.class::cast).findFirst().orElseThrow();
            final var parameters = new ArrayList<>(error.parameters());
            final var syntax = new Diagnostic(error.fragment().orElseThrow(), Phase.SYNTAX,
                Severity.ERROR, error.code(), parameters);
            parameters.add("not part of the diagnostic");
            assertEquals(error.parameters(), syntax.parameters());
            assertThrows(UnsupportedOperationException.class, () -> syntax.parameters().add("more"));

            final var checking = new Diagnostic(null, Phase.SEMANTIC,
                Severity.ERROR, "type.invalidOperand", List.of("int"));
            final var unsupported = new Diagnostic(null, Phase.SEMANTIC,
                Severity.WARNING, "analysis.unsupportedConstruct", List.of("int"));
            final Node dereference = parsed.treeNodes().stream().filter(Dereference.class::isInstance)
                .findFirst().orElseThrow();
            final Graph annotated = GraphPassGroup.run(parsed,
                List.of((graph, writer) -> {
                    writer.addDiagnostic(error, syntax);
                    writer.addDiagnostic(dereference, checking);
                    writer.addDiagnostic(dereference, unsupported);
                }), workers);
            final Graph restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(annotated));
            final Node anchor = restored.treeNodes().stream().filter(ErrorExpression.class::isInstance)
                .findFirst().orElseThrow();
            final List<Diagnostic> diagnostics = restored.nodes().stream().filter(Diagnostic.class::isInstance)
                .map(Diagnostic.class::cast).toList();
            assertEquals(3, diagnostics.size());
            assertEquals(3, diagnostics.stream().map(Diagnostic::code).distinct().count());
            final Diagnostic fromSyntax = diagnostics.stream().filter(node -> node.phase() == Phase.SYNTAX)
                .findFirst().orElseThrow();
            assertEquals(error.code(), fromSyntax.code());
            assertEquals(Severity.ERROR, fromSyntax.severity());
            assertEquals(Set.of(new Edge(fromSyntax, Relation.HAS_DIAGNOSTIC)), restored.edges(anchor));
            assertTrue(diagnostics.stream().filter(node -> node.phase() == Phase.SEMANTIC)
                .allMatch(node -> node.fragment().isEmpty()));
            assertEquals(error.property(Properties.ERROR_PARAMETERS), fromSyntax.property(Properties.ERROR_PARAMETERS));
        }
    }

    @Test
    void diagnosticEdgesRejectIncorrectTargetTypes() {
        final var expression = new IntegerLiteral(null, 0);
        final var diagnostic = new Diagnostic(null, Phase.SEMANTIC, Severity.ERROR, "type.test", List.of());
        assertThrows(IllegalArgumentException.class, () -> Graph.builder().setRoot(expression)
            .addEdge(diagnostic, expression, Relation.HAS_DIAGNOSTIC));
        assertThrows(IllegalArgumentException.class,
            () -> new Diagnostic(null, Phase.SEMANTIC, Severity.ERROR, " ", List.of()));
    }

    private static void assertRange(final Fragment expected, final Fragment actual) {
        assertEquals(expected.source().name(), actual.source().name());
        assertEquals(expected.begin(), actual.begin());
        assertEquals(expected.end(), actual.end());
    }
}
