/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.visualization;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Node;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** A projection of one immutable graph. Structural roles are independent of CPG relations. */
final class GraphView {
    record Child(String role, Node node) { }

    final Graph graph;
    private final boolean full;
    final Set<Relation> relations;
    final Set<Node> visible = Collections.newSetFromMap(new IdentityHashMap<>());

    GraphView(Graph graph, ViewOptions options) {
        this.graph = graph;
        this.relations = options.relations();
        full = options.template() == ViewOptions.Template.FULL;
        if (full) {
            selectFull();
        } else {
            selectBranches(options);
        }
    }

    private void selectFull() {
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

    private record Visit(Node node, int depth) { }

    private void selectBranches(ViewOptions options) {
        var pending = new ArrayDeque<Visit>();
        pending.push(new Visit(graph.root(), -1));
        while (!pending.isEmpty()) {
            var visit = pending.pop();
            var node = visit.node();
            int depth = visit.depth();
            if (options.template() == ViewOptions.Template.OUTLINE) {
                visible.add(node);
                if (node.type().name().equals("block")) {
                    continue;
                }
            } else {
                if (options.rootMatches(graph, node)) {
                    depth = 0;
                }
                if (depth >= 0 && depth <= options.maxDepth()) {
                    visible.add(node);
                }
            }
            // Continue beyond a depth boundary: each nested match starts again at zero.
            for (var child : children(node).reversed()) {
                pending.push(new Visit(child.node(), depth < 0 ? -1 : depth + 1));
            }
        }
    }

    long hiddenChildren(Node node) {
        return full ? 0 : children(node).stream().filter(child -> !visible.contains(child.node())).count();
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
        return visible.isEmpty() ? List.of(Nothing.INSTANCE) : graph.nodes().stream().filter(visible::contains).toList();
    }
}
