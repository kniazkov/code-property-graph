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
    private static final String SERIF = "Times New Roman,Liberation Serif,Times,serif";

    private DotWriter() { }

    public static String render(Graph graph, Set<Relation> relations) {
        return render(graph, ViewOptions.full(relations));
    }

    public static String render(Graph graph, ViewOptions options) {
        var view = new GraphView(graph, options);
        var nodes = view.nodes();
        var styles = new DiagnosticStyles(view);
        var ids = new IdentityHashMap<Node, Integer>();
        var out = new StringBuilder("digraph CPG {\n  graph [class=\"cpg\", rankdir=TB, bgcolor=\"white\"];\n")
            .append("  node [shape=box, style=rounded, width=0, height=0, margin=\"0.09,0.06\", fontname=\"")
            .append(SERIF).append("\", fontsize=11, penwidth=0.65];\n")
            .append("  edge [fontname=\"").append(SERIF).append("\", fontsize=9, penwidth=0.65, arrowsize=0.65];\n");
        for (var node : nodes) {
            int id = ids.size();
            ids.put(node, id);
            out.append("  n").append(id).append(" [label=<<B>").append(html(node.type().name())).append("</B>");
            var mark = styles.mark(node);
            if (mark != null) {
                marker(out, mark, "");
            }
            long hidden = view.hiddenChildren(node);
            if (hidden > 0) {
                out.append(" … (+").append(hidden).append(")");
            }
            for (var level : DiagnosticStyles.Mark.values()) {
                int count = styles.count(node, level);
                if (count > 0) {
                    marker(out, level, Integer.toString(count));
                }
            }
            graph.properties(node).entrySet().stream().sorted(Comparator.comparing(e -> e.getKey().name()))
                .forEach(e -> property(out, e.getKey().name(), e.getValue()));
            out.append(">");
            if (hidden > 0) {
                out.append(", shape=folder, style=solid");
            }
            if (mark != null) {
                out.append(", color=\"").append(mark.color).append('"');
            }
            out.append("];\n");
        }
        for (var node : nodes) {
            for (var child : GraphView.children(node)) {
                if (ids.containsKey(child.node())) {
                    edge(out, ids.get(node), ids.get(child.node()), child.role(), "solid", null);
                }
            }
            graph.edges(node).stream().filter(e -> view.relations.contains(e.relation()) && ids.containsKey(e.node()))
                .sorted(Comparator.comparing((Edge e) -> e.relation()).thenComparing(e -> ids.get(e.node())))
                .forEach(e -> edge(out, ids.get(node), ids.get(e.node()), e.relation().name(), "dashed",
                    e.relation() == Relation.HAS_DIAGNOSTIC ? styles.mark(e.node()) : null));
        }
        return out.append("}\n").toString();
    }

    private static void property(StringBuilder out, String name, Object value) {
        out.append("<BR/>").append(html(name)).append(": ");
        String text = html(value.toString());
        if (text.isBlank()) {
            // Graphviz rejects an empty FONT element.
            out.append(text);
        } else {
            out.append("<FONT COLOR=\"#1d4ed8\">").append(text).append("</FONT>");
        }
    }

    private static void marker(StringBuilder out, DiagnosticStyles.Mark mark, String count) {
        out.append("<FONT COLOR=\"").append(mark.color).append("\"> ").append(mark.symbol)
            .append(count).append("</FONT>");
    }

    private static void edge(StringBuilder out, int from, int to, String label, String style, DiagnosticStyles.Mark mark) {
        // SVG viewers preserve a leading non-breaking space.
        out.append("  n").append(from).append(" -> n").append(to).append(" [label=\"\u00a0")
            .append(label.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "").replace("\n", "\\n"))
            .append("\", style=").append(style);
        if (mark != null) {
            out.append(", color=\"").append(mark.color).append("\"");
        }
        out.append("];\n");
    }

    private static String html(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("\\", "&#92;").replace("\r", "").replace("\n", "<BR/>");
    }
}
