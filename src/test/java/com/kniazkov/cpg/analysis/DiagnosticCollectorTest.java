/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Diagnostic.Phase;
import com.kniazkov.cpg.tree.Diagnostic.Severity;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class DiagnosticCollectorTest {

    @Test
    void collectsSyntaxAndAlreadyPublishedSemanticReportsInSourceOrder() throws Exception {
        final var source = new StringSource("sample.cpp", "bad;\r\nmore;");
        final var early = new ErrorExpression(source.fragment(3, 3), "syntax.missing", List.of("operand"));
        final var after = new ErrorStatement(source.fragment(6, 10), "syntax.missing", List.of("operand"));
        final var statement = new ExpressionStatement(source.fragment(0, 4), early);
        final var root = new Block(source.fragment(0, 11), List.of(after, statement));
        final var syntax = new Diagnostic(early.fragment().orElseThrow(), Phase.SYNTAX, Severity.ERROR,
            early.code(), early.parameters());
        final var warning = new Diagnostic(source.fragment(8, 9), Phase.SEMANTIC, Severity.WARNING,
            "semantic.warning", List.of("sample"));
        final var info = new Diagnostic(null, Phase.SEMANTIC, Severity.INFO,
            "semantic.info", List.of());
        final Graph input = Graph.builder().setRoot(root).addEdge(early, syntax, Relation.HAS_DIAGNOSTIC).create();
        final Graph combined;
        try (var workers = Executors.newFixedThreadPool(2)) {
            combined = GraphPassGroup.run(input, List.of((graph, writer) -> {
                writer.addDiagnostic(after, warning);
                writer.addDiagnostic(statement, warning);
                writer.addDiagnostic(after, new Diagnostic(source.fragment(8, 9), Phase.SEMANTIC,
                    Severity.WARNING, "semantic.warning", List.of("sample")));
                writer.addDiagnostic(after, info);
            }), workers);
        }
        assertSame(root, combined.root());
        assertTrue(input.edges(after).isEmpty());
        final Graph restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(combined));
        for (final Graph graph : List.of(combined, restored)) {
            final List<Diagnostic> result = DiagnosticCollector.collect(graph);
            assertEquals(List.of("syntax.missing", "syntax.missing", "semantic.warning", "semantic.info"),
                result.stream().map(Diagnostic::code).toList());
            assertEquals(List.of(Severity.ERROR, Severity.ERROR, Severity.WARNING, Severity.INFO),
                result.stream().map(Diagnostic::severity).toList());
            assertEquals(List.of(3, 6, 8), result.stream().flatMap(diagnostic -> diagnostic.fragment().stream())
                .map(range -> range.begin().offset()).toList());
            assertEquals(2, result.get(1).fragment().orElseThrow().begin().line());
            assertEquals(List.of("operand"), result.getFirst().parameters());
            assertEquals(List.of("sample"), result.get(2).parameters());
        }
    }

    @Test
    void neverReportsSpeculativeOrDiscardedAlternatives() {
        final var source = new StringSource("ambiguous.cpp", "T * x;");
        final var range = source.fragment(0, 6);
        final var left = new ErrorExpression(range, "syntax.left", List.of());
        final var right = new ErrorExpression(range, "syntax.right", List.of());
        final var declaration = new Declaration(range, "T", List.of(new Declarator(range, "x", List.of(), left)));
        final var expression = new ExpressionStatement(range, right);
        final var unresolved = new AmbiguousStatement(range, declaration, expression);
        final var warning = new Diagnostic(range, Phase.SEMANTIC, Severity.WARNING, "semantic.discarded", List.of());
        final var outside = new Diagnostic(null, Phase.SEMANTIC, Severity.INFO, "semantic.choice", List.of());
        final var pending = Graph.builder().setRoot(unresolved)
            .addEdge(unresolved, outside, Relation.HAS_DIAGNOSTIC)
            .addEdge(left, warning, Relation.HAS_DIAGNOSTIC).create();
        assertEquals(List.of(outside), DiagnosticCollector.collect(pending));

        // A resolved tree no longer has a path to the discarded edge source.
        final var selected = Graph.builder().setRoot(expression).addEdge(left, warning, Relation.HAS_DIAGNOSTIC).create();
        assertTrue(selected.nodes().contains(left));
        assertEquals(List.of("syntax.right"), DiagnosticCollector.collect(selected).stream()
            .map(Diagnostic::code).toList());
    }

    @Test
    void localizesTheSameResultWithoutReadingOrChangingTheGraphAgain() {
        final var source = new StringSource("messages.cpp", "x;");
        final var syntax = new ErrorStatement(source.fragment(0, 1), "syntax.unrecognized", List.of("x"));
        final var result = DiagnosticCollector.collect(Graph.builder().setRoot(syntax).create());
        final var diagnostic = result.getFirst();
        final var us = new DiagnosticMessages(Locale.US,
            Map.of("syntax.unrecognized", "Unrecognized token: {0}"));
        final var uk = new DiagnosticMessages(Locale.UK,
            Map.of("syntax.unrecognized", "Unrecognised token: {0}"));
        assertEquals("Unrecognized token: x", us.format(diagnostic));
        assertEquals("Unrecognised token: x", uk.format(diagnostic));
        assertEquals("syntax.unrecognized", new DiagnosticMessages(Locale.ROOT, Map.of()).format(diagnostic));
        assertEquals("syntax.unrecognized", diagnostic.code());
        assertEquals(List.of("x"), diagnostic.parameters());
        assertEquals(source.fragment(0, 1), diagnostic.fragment().orElseThrow());
    }
}
