/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Node;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Moves to a new syntax snapshot and invalidates derived analysis after a tree edit.
 */
public final class GraphTreeReplacer {

    private GraphTreeReplacer() {
    }

    /**
     * Replaces structural occurrences by instance identity.
     *
     * <p>If the root changes, the new graph contains only the edited tree.
     * Own node properties and fragments remain part of the tree, but all graph
     * edges, pass properties (including any diagnostic markers), and detached
     * analysis vertices must be recomputed. Even an unchanged node can depend
     * on a declaration, scope or expression in the replaced branch.
     * An edit that leaves the root unchanged returns the original snapshot.</p>
     *
     * @param input the unchanged original graph
     * @param replacements the original nodes and their replacements
     * @return the new graph, or empty if the replacement cannot form a valid tree
     */
    public static Optional<Graph> replace(
        final Graph input, final Map<Node, Node> replacements
    ) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(replacements, "replacements");
        return NodeReplacer.replace(input.root(), new IdentityHashMap<>(replacements))
            .flatMap(root -> snapshot(input, root));
    }

    private static Optional<Graph> snapshot(final Graph input, final Node root) {
        if (root == input.root()) {
            return Optional.of(input);
        }
        try {
            return Optional.of(Graph.builder().setRoot(root).create());
        } catch (final IllegalArgumentException exception) {
            // A replacement may reuse an occurrence already in the tree or contain a cycle.
            return Optional.empty();
        }
    }
}
