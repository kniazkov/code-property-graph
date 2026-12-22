/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Source;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

/** Marks syntax occurrences controlled by an uncertain branch without following semantic edges. */
final class ConditionalPresence {
    private ConditionalPresence() {
    }

    static void attach(final Graph.Builder builder, final Node unit, final List<Fragment> ranges) {
        if (ranges.isEmpty()) {
            return;
        }
        final var bySource = new IdentityHashMap<Source, List<Fragment>>();
        for (final var range : ranges) {
            bySource.computeIfAbsent(range.source(), source -> new ArrayList<>()).add(range);
        }
        final var indexes = new IdentityHashMap<Source, Index>();
        bySource.forEach((source, spans) -> indexes.put(source, new Index(spans)));
        final var pending = new ArrayDeque<Node>();
        addChildren(pending, unit);
        while (!pending.isEmpty()) {
            final var node = pending.pop();
            node.fragment().ifPresent(range -> {
                final var index = indexes.get(range.source());
                // Containment, not overlap: a conditional argument does not make the common call conditional.
                if (index != null && index.contains(range)) {
                    builder.addProperty(node, Properties.MAY_BE_ABSENT, true);
                }
            });
            addChildren(pending, node);
        }
    }

    private static void addChildren(final ArrayDeque<Node> pending, final Node node) {
        node.type().children().forEach(child -> pending.addAll(node.children(child.tag())));
    }

    private static final class Index {
        private final int[] starts;
        private final int[] furthestEnds;

        Index(final List<Fragment> ranges) {
            ranges.sort(Comparator.comparingInt(range -> range.begin().offset()));
            starts = new int[ranges.size()];
            furthestEnds = new int[ranges.size()];
            int maximum = -1;
            for (int i = 0; i < starts.length; i++) {
                final var range = ranges.get(i);
                starts[i] = range.begin().offset();
                maximum = Math.max(maximum, range.end().offset());
                furthestEnds[i] = maximum;
            }
        }

        boolean contains(final Fragment range) {
            final int start = range.begin().offset();
            int low = 0;
            int high = starts.length;
            while (low < high) {
                final int middle = (low + high) >>> 1;
                if (starts[middle] <= start) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            return low > 0 && furthestEnds[low - 1] > start && furthestEnds[low - 1] >= range.end().offset();
        }
    }
}
