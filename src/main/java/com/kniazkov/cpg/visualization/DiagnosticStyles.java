/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.visualization;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.tree.Diagnostic.Severity;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import java.util.IdentityHashMap;
import java.util.Map;

/** Annotations computed from the original reports and the final union of visible branches. */
final class DiagnosticStyles {
    enum Mark {
        ERROR("!", "#b42318"), WARNING("⚠", "#a15c00");

        final String symbol;
        final String color;
        Mark(String symbol, String color) { this.symbol = symbol; this.color = color; }
    }

    private final Map<Node, Mark> direct = new IdentityHashMap<>();
    private final Map<Node, int[]> hidden = new IdentityHashMap<>();

    DiagnosticStyles(GraphView view) {
        for (var finding : DiagnosticCollector.findings(view.graph)) {
            Severity severity = finding.diagnostic().severity();
            if (severity == Severity.INFO) {
                continue;
            }
            Mark mark = severity == Severity.ERROR ? Mark.ERROR : Mark.WARNING;
            boolean shown = false;
            for (var anchor : finding.anchors()) {
                if (view.visible.contains(anchor)) {
                    direct.merge(anchor, mark, (a, b) -> a == Mark.ERROR ? a : b);
                    shown = true;
                }
            }
            if (!shown) {
                for (var anchor : finding.anchors()) {
                    Node parent = view.graph.parent(anchor).orElse(null);
                    while (parent != null && !view.visible.contains(parent)) {
                        parent = view.graph.parent(parent).orElse(null);
                    }
                    if (parent != null) {
                        hidden.computeIfAbsent(parent, key -> new int[Mark.values().length])[mark.ordinal()]++;
                        break; // A report shared by multiple anchors contributes once.
                    }
                }
            }
        }
    }

    Mark mark(Node node) {
        return node.property(Properties.DIAGNOSTIC_SEVERITY).map(value -> switch (value) {
            case "ERROR" -> Mark.ERROR;
            case "WARNING" -> Mark.WARNING;
            default -> null;
        }).orElse(direct.get(node));
    }

    int count(Node node, Mark mark) {
        var counts = hidden.get(node);
        return counts == null ? 0 : counts[mark.ordinal()];
    }
}
