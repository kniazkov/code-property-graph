/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.Node;
import java.util.Objects;

/**
 * A relation from a node to another node.
 *
 * <p>The source of the relation is the node that owns this edge; {@code node}
 * is the related (target) node and {@code relation} is the kind of the
 * relation. The target is compared by instance identity.</p>
 *
 * @param node     the related node
 * @param relation the relation kind
 */
public record Edge(Node node, Relation relation) {

    /**
     * Creates an edge, rejecting {@code null} components.
     *
     * @param node     the related node
     * @param relation the relation kind
     */
    public Edge {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(relation, "relation");
    }

    @Override
    public boolean equals(final Object other) {
        return other instanceof Edge edge && node == edge.node && relation == edge.relation;
    }

    @Override
    public int hashCode() {
        return 31 * System.identityHashCode(node) + relation.hashCode();
    }
}
