/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.visualization;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Node;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** A projection of one immutable graph. Structural roles are independent of CPG relations. */
final class GraphView {
    record Child(String role, Node node) { }

    final Graph graph;
    final Set<Relation> relations;
    final Set<Node> visible = Collections.newSetFromMap(new IdentityHashMap<>());

    GraphView(Graph graph, Set<Relation> relations) {
        this.graph = graph;
        this.relations = Set.copyOf(relations);
        visible.addAll(graph.treeNodes());
        if (relations.size() == Relation.values().length) {
            visible.addAll(graph.nodes());
        } else {
            for (var node : graph.nodes()) {
                for (var edge : graph.edges(node)) {
                    if (relations.contains(edge.relation())) {
                        visible.add(node);
                        visible.add(edge.node());
                    }
                }
            }
        }
    }

    static List<Child> children(Node node) {
        var children = new ArrayList<Child>();
        for (var role : node.type().children()) {
            for (var child : node.children(role.tag())) {
                children.add(new Child(role.tag(), child));
            }
        }
        return children;
    }

    List<Node> nodes() {
        return graph.nodes().stream().filter(visible::contains).toList();
    }
}
