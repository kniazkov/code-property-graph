/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/2", title = "Redefining Object-Like Macros", missing = {
    "Evaluate the changed definition at a function-like invocation; conflicting definitions recover with a warning."
})
class CppMacroRedefinitionStatementTest {
    @Test
    void warningRecoveryActivatesTheNewDefinitionWithoutChangingEarlierLinks() throws Exception {
        final String code = "#define TILE 16\nint before() { return TILE; }\n#define TILE 32\n"
            + "int after() { return TILE; }\n#if 0\n#define TILE 64\n#endif\n"
            + "int still() { return TILE; }\n#undef TILE\n#define TILE 48\nint last() { return TILE; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(code);
            final var roundTrip = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
            for (final var current : List.of(graph, roundTrip)) {
                final var functions = ((TranslationUnit) current.root()).functions();
                final var values = functions.stream().map(function ->
                    (IntegerLiteral) ((Return) function.body().statements().getFirst()).expression().orElseThrow()).toList();
                assertEquals(List.of(16, 32, 32, 48), values.stream().map(IntegerLiteral::value).toList());
                final var oldDefinition = definition(current, values.getFirst());
                final var newDefinition = definition(current, values.get(1));
                assertNotSame(oldDefinition, newDefinition);
                assertEquals(1, oldDefinition.fragment().orElseThrow().begin().line());
                assertEquals(3, newDefinition.fragment().orElseThrow().begin().line());
                final var findings = DiagnosticCollector.collect(current);
                assertEquals(1, findings.size());
                assertEquals(Diagnostic.Severity.WARNING, findings.getFirst().severity());
                assertEquals("preprocessing.macroRedefinition", findings.getFirst().code());
                assertEquals(newDefinition.fragment().orElseThrow().begin(), findings.getFirst().fragment().orElseThrow().begin());
            }
        }
    }

    @Test
    void identicalObjectRedefinitionIsAccepted() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("#define Y 2\n#define Y 2\nint f() { return Y; }\n");
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
        }
    }

    private static Node definition(final Graph graph, final Node value) {
        return target(graph, target(graph, value, Relation.HAS_MACRO_EXPANSION), Relation.HAS_MACRO_DEFINITION);
    }

    private static Node target(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation)
            .map(Edge::node).findFirst().orElseThrow();
    }
}
