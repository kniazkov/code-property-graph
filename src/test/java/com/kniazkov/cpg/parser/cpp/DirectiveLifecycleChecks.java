/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.MacroOrigin;
import java.util.Comparator;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

final class DirectiveLifecycleChecks {
    private DirectiveLifecycleChecks() { }

    static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }

    static IntegerLiteral value(final Graph graph, final String function) {
        return assertInstanceOf(IntegerLiteral.class, ungroup(expression(graph, function)));
    }

    static Node expression(final Graph graph, final String function) {
        final var fn = ((TranslationUnit) graph.root()).functions().stream()
            .filter(f -> f.name().equals(function)).findFirst().orElseThrow();
        return assertInstanceOf(Return.class, fn.body().statements().getFirst()).expression().orElseThrow();
    }

    static List<Integer> binaryValues(final Node expression, final Class<? extends BinaryOperator> operator) {
        final var binary = assertInstanceOf(operator, ungroup(expression));
        return List.of(assertInstanceOf(IntegerLiteral.class, ungroup(binary.left())).value(),
            assertInstanceOf(IntegerLiteral.class, ungroup(binary.right())).value());
    }

    static Node ungroup(final Node expression) {
        Node operand = expression;
        while (operand instanceof Grouping grouping) {
            operand = grouping.expression();
        }
        return operand;
    }

    static Node assertBinding(final Graph graph, final String function, final String macro,
                              final int useLine, final int definitionLine) {
        final var literal = value(graph, function);
        final var expansion = targets(graph, literal, Relation.HAS_MACRO_EXPANSION).getFirst();
        assertEquals(macro, name(graph, expansion));
        assertEquals(useLine, expansion.fragment().orElseThrow().begin().line());
        assertEquals(literal.fragment().orElseThrow().begin(), expansion.fragment().orElseThrow().begin());
        final var definition = targets(graph, expansion, Relation.HAS_MACRO_DEFINITION).getFirst();
        assertEquals(macro, name(graph, definition));
        assertEquals(definitionLine, definition.fragment().orElseThrow().begin().line());
        return expansion;
    }

    static List<Integer> definitionLines(final Graph graph, final String macro) {
        return targets(graph, graph.root(), Relation.HAS_MACRO_DEFINITION).stream().filter(n -> name(graph, n).equals(macro))
            .map(n -> n.fragment().orElseThrow().begin().line()).sorted().toList();
    }

    static List<String> writtenTokens(final Graph graph, final String macro) {
        final var definition = targets(graph, graph.root(), Relation.HAS_MACRO_DEFINITION).stream()
            .filter(n -> name(graph, n).equals(macro)).findFirst().orElseThrow();
        return targets(graph, definition, Relation.HAS_MACRO_TOKEN).stream()
            .sorted(Comparator.comparingInt(n -> graph.property(n, MacroOrigin.TOKEN_INDEX).orElseThrow()))
            .map(n -> name(graph, n)).toList();
    }

    static List<String> expansionNames(final Graph graph, final Node from) {
        return targets(graph, from, Relation.HAS_MACRO_EXPANSION).stream().map(n -> name(graph, n)).sorted().toList();
    }

    static String name(final Graph graph, final Node node) {
        return graph.property(node, Properties.NAME).orElseThrow();
    }

    static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }
}
