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
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.MacroOrigin;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/5", title = "Unique Parameter Names")
class CppFunctionMacroParametersStatementTest {
    @Test
    void distinctParametersSubstituteIndependentlyThroughTheirReversedUses() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse("""
                #define MUL(a, b) ((b) * (a))
                int value() { return MUL(2, 3); }
                """));
            assertTrue(com.kniazkov.cpg.analysis.DiagnosticCollector.collect(graph).isEmpty());
            final var expression = DirectiveLifecycleChecks.expression(graph, "value");
            assertEquals(List.of(3, 2), DirectiveLifecycleChecks.binaryValues(expression, com.kniazkov.cpg.tree.Multiplication.class));
            final var binary = (com.kniazkov.cpg.tree.Multiplication) DirectiveLifecycleChecks.ungroup(expression);
            for (final var entry : java.util.Map.of(binary.left(), 1, binary.right(), 0).entrySet()) {
                final var origin = DirectiveLifecycleChecks.targets(graph, DirectiveLifecycleChecks.ungroup(entry.getKey()),
                    com.kniazkov.cpg.graph.Relation.MACRO_ARGUMENT_ORIGIN).getFirst();
                assertEquals(entry.getValue(), graph.property(origin, com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow());
            }
        }
    }

    @Test
    void keepsTheFirstSignatureAndRoundTripsMacroParameterCoordinates() throws Exception {
        final String text = "#define LOAD(x) ((x) + 1)\n#define LOAD(x, x) 0\n#define ZERO() 7\n"
            + "#define TWO(a, b) a+b\n#define OPEN(a, b 9\n#define F (x)\n"
            + "#ifdef LOAD\nint active() { return 1; }\n#endif\nint plain() { return LOAD; }\n";
        final var source = new StringSource(text);
        final var preprocessing = CppPreprocessor.scan(source);
        assertEquals(List.of("x"), preprocessing.macros().get("LOAD").parameters().stream()
            .map(CppPreprocessor.MacroToken::spelling).toList());
        assertTrue(preprocessing.expansions().isEmpty());
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var original = parser.parse(source);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                assertEquals(List.of("active", "plain"),
                    ((TranslationUnit) graph.root()).functions().stream().map(Function::name).toList());
                assertEquals(List.of(2, 5), DiagnosticCollector.collect(graph).stream()
                    .map(item -> item.fragment().orElseThrow().begin().line()).toList());
                final var nodes = targets(graph, graph.root(), Relation.HAS_MACRO_DEFINITION);
                assertEquals(List.of("LOAD", "ZERO", "TWO", "F"), nodes.stream()
                    .map(node -> graph.property(node, Properties.NAME).orElseThrow()).toList());
                assertEquals(List.of("functionLike", "functionLike", "functionLike", "objectLike"), nodes.stream()
                    .map(node -> graph.property(node, MacroOrigin.MACRO_KIND).orElseThrow()).toList());
                assertEquals("LOAD", actual(text, targets(graph, nodes.getFirst(), Relation.HAS_MACRO_NAME).getFirst()));
                assertEquals(List.of("x"), targets(graph, nodes.getFirst(), Relation.HAS_MACRO_PARAMETER).stream()
                    .map(node -> actual(text, node)).toList());
                assertTrue(targets(graph, nodes.get(1), Relation.HAS_MACRO_PARAMETER).isEmpty());
                assertEquals(List.of("a", "b"), targets(graph, nodes.get(2), Relation.HAS_MACRO_PARAMETER).stream()
                    .map(node -> actual(text, node)).toList());
            }
        }
    }

    private static List<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(Edge::node)
            .sorted(Comparator.comparingInt(node -> node.fragment().orElseThrow().begin().offset())).toList();
    }

    private static String actual(final String source, final Node node) {
        final var range = node.fragment().orElseThrow();
        return source.substring(range.begin().offset(), range.end().offset());
    }
}
