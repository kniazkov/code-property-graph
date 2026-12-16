/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.visualization;

import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Node;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Set;

/** Renders structural and selected analysis edges whose endpoints are both visible. */
public final class DotWriter {
    private DotWriter() { }

    public static String render(Graph graph, Set<Relation> relations) {
        return render(graph, ViewOptions.full(relations));
    }

    public static String render(Graph graph, ViewOptions options) {
        var view = new GraphView(graph, options);
        var nodes = view.nodes();
        var ids = new IdentityHashMap<Node, Integer>();
        var out = new StringBuilder("digraph CPG {\n  graph [rankdir=TB, bgcolor=\"white\"];\n")
            .append("  node [shape=box, style=rounded, fontname=\"sans-serif\", fontsize=11];\n")
            .append("  edge [fontname=\"sans-serif\", fontsize=9];\n");
        for (var node : nodes) {
            int id = ids.size();
            ids.put(node, id);
            out.append("  n").append(id).append(" [label=<<B>").append(html(node.type().name())).append("</B>");
            long hidden = view.hiddenChildren(node);
            if (hidden > 0) {
                out.append(" … (+").append(hidden).append(")");
            }
            graph.properties(node).entrySet().stream().sorted(Comparator.comparing(e -> e.getKey().name()))
                .forEach(e -> out.append("<BR/>").append(html(e.getKey().name() + "=" + e.getValue())));
            out.append(">];\n");
        }
        for (var node : nodes) {
            for (var child : GraphView.children(node)) {
                if (ids.containsKey(child.node())) {
                    edge(out, ids.get(node), ids.get(child.node()), child.role(), "solid");
                }
            }
            graph.edges(node).stream().filter(e -> view.relations.contains(e.relation()) && ids.containsKey(e.node()))
                .sorted(Comparator.comparing((Edge e) -> e.relation()).thenComparing(e -> ids.get(e.node())))
                .forEach(e -> edge(out, ids.get(node), ids.get(e.node()), e.relation().name(), "dashed"));
        }
        return out.append("}\n").toString();
    }

    private static void edge(StringBuilder out, int from, int to, String label, String style) {
        out.append("  n").append(from).append(" -> n").append(to).append(" [label=<")
            .append(html(label)).append(">, style=").append(style).append("];\n");
    }

    private static String html(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("\\", "&#92;").replace("\r", "").replace("\n", "<BR/>");
    }
}
