/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Validates persisted default availability without writing any analysis facts. */
final class DefaultArgumentProjection {
    private DefaultArgumentProjection() { }

    static Optional<DefaultArguments> read(final Graph graph, final Function function) {
        Objects.requireNonNull(function);
        if (!graph.treeNodes().contains(function) || !committed(graph, function)) return Optional.empty();
        final var value = graph.property(function, Properties.DEFAULT_ARGUMENT_STATUS).orElse(null);
        final var count = graph.property(function, Properties.DEFAULT_ARGUMENT_COUNT).orElse(null);
        if (value == null || count == null || count < 0) return Optional.empty();
        final DefaultArguments.Status status;
        try {
            status = DefaultArguments.Status.valueOf(value);
        } catch (final IllegalArgumentException invalid) {
            return Optional.empty();
        }
        final var targets = graph.edges(function).stream().filter(edge -> edge.relation() == Relation.AVAILABLE_DEFAULT)
            .map(Edge::node).toList();
        if (targets.size() != count) return Optional.empty();
        if (status == DefaultArguments.Status.UNPROVEN) {
            return targets.isEmpty() ? Optional.of(new DefaultArguments(status, List.of())) : Optional.empty();
        }
        // A self-consistent count alone cannot prove completeness: a corrupt
        // import could remove an earlier slot and lower the count as well.
        final var expected = DefaultArgumentHistory.provedSlots(graph, function).orElse(null);
        if (expected == null || expected.size() != count
            || expected.stream().anyMatch(slot -> targets.stream().noneMatch(node -> node == slot.parameter()))) {
            return Optional.empty();
        }
        return Optional.of(new DefaultArguments(status, expected));
    }

    private static boolean committed(final Graph graph, final Function function) {
        for (Node child = function, parent = graph.parent(child).orElse(null); parent != null;
             child = parent, parent = graph.parent(child).orElse(null)) {
            if (parent instanceof AlternativeNode choice && choice.alternatives().contains(child)) return false;
        }
        return true;
    }
}
