/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppMacroProvenanceTest {
    @Test
    void reachesOperatorLiteralAndEmptyInvocationThroughOrdinaryGraphEdges() throws Exception {
        final String text = "#define PLUS +\n#define N 16\n#define NOTHING\n"
            + "int sum(int a) { return NOTHING a PLUS N; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("macros.cpp", text));
            for (final var graph : List.of(original, roundTrip(original))) {
                final var addition = expression(graph, 0);
                final var literal = addition.children("right").getFirst();
                assertEquals("a PLUS N", spelling(text, addition));
                final var plus = byName(graph, addition, Relation.HAS_MACRO_EXPANSION, "PLUS");
                final var number = byName(graph, literal, Relation.HAS_MACRO_EXPANSION, "N");
                final var empty = byName(graph, graph.root(), Relation.HAS_MACRO_EXPANSION, "NOTHING");
                assertSame(plus, byName(graph, graph.root(), Relation.HAS_MACRO_EXPANSION, "PLUS"));
                assertEquals("PLUS", spelling(text, plus));
                assertEquals("N", spelling(text, number));
                assertEquals("NOTHING", spelling(text, empty));
                assertTrue(targets(graph, empty, Relation.HAS_MACRO_TOKEN).isEmpty());
                assertTrue(targets(graph, addition, Relation.HAS_MACRO_EXPANSION).stream().noneMatch(node -> node == empty));
                final var emitted = targets(graph, number, Relation.HAS_MACRO_TOKEN).getFirst();
                final var written = targets(graph, emitted, Relation.MACRO_TOKEN_ORIGIN).getFirst();
                final var definition = targets(graph, number, Relation.HAS_MACRO_DEFINITION).getFirst();
                assertSame(written, targets(graph, definition, Relation.HAS_MACRO_TOKEN).getFirst());
                assertEquals("16", spelling(text, written));
                assertEquals("N", spelling(text, emitted));
            }
        }
    }

    @Test
    void keepsNestedInvocationIdentityAndEarlierDefinitionAcrossRedefinition() throws Exception {
        final String text = "#define A B\n#define B 7\nint first() { return A; }\n"
            + "int second() { return A; }\n#undef B\n#define B 9\nint last() { return A; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("chain.cpp", text));
            for (final var graph : List.of(original, roundTrip(original))) {
                final var first = byName(graph, expression(graph, 0), Relation.HAS_MACRO_EXPANSION, "A");
                final var second = byName(graph, expression(graph, 1), Relation.HAS_MACRO_EXPANSION, "A");
                final var last = byName(graph, expression(graph, 2), Relation.HAS_MACRO_EXPANSION, "A");
                assertNotSame(first, second);
                assertNotSame(nested(graph, first), nested(graph, second));
                assertSame(definition(graph, nested(graph, first)), definition(graph, nested(graph, second)));
                assertNotSame(definition(graph, nested(graph, first)), definition(graph, nested(graph, last)));
                assertEquals("#define B 7", spelling(text, definition(graph, nested(graph, first))));
                assertEquals("#define B 9", spelling(text, definition(graph, nested(graph, last))));
                assertEquals("B", spelling(text, nested(graph, first)));
            }
        }
    }

    private static Node nested(final Graph graph, final Node expansion) {
        return targets(graph, expansion, Relation.NESTED_MACRO_EXPANSION).getFirst();
    }

    private static Node definition(final Graph graph, final Node expansion) {
        return targets(graph, expansion, Relation.HAS_MACRO_DEFINITION).getFirst();
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }

    private static Node expression(final Graph graph, final int function) {
        final var root = (TranslationUnit) graph.root();
        return ((Return) root.functions().get(function).body().statements().getFirst()).expression().orElseThrow();
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(Edge::node)
            .sorted(Comparator.comparingInt(item -> item.fragment().orElseThrow().begin().offset())).toList();
    }

    private static Node byName(final Graph graph, final Node node, final Relation relation, final String name) {
        return targets(graph, node, relation).stream()
            .filter(item -> graph.property(item, Properties.NAME).orElseThrow().equals(name)).findFirst().orElseThrow();
    }

    private static String spelling(final String text, final Node node) {
        final var fragment = node.fragment().orElseThrow();
        return text.substring(fragment.begin().offset(), fragment.end().offset());
    }
}
