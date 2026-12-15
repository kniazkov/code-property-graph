/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Node;
import java.util.List;

/** Adapts a CPG to an intraprocedural successor function for a forward analysis. */
public final class CfgSuccessors {

    private CfgSuccessors() {
    }

    /** Returns distinct targets of sequencing and branch edges from the point. */
    public static List<Node> of(final Graph graph, final Node point) {
        return graph.edges(point).stream().filter(edge -> switch (edge.relation()) {
            case CFG_NEXT, CFG_TRUE, CFG_FALSE -> true;
            // Neither callable targets nor unordered evaluation membership are continuations.
            default -> false;
        }).map(Edge::node).distinct().toList();
    }
}
