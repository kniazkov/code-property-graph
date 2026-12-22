/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.Optional;

/** Reads numeric #line checkpoints without changing physical source coordinates. */
public final class PresumedLocations {
    public static final Property<Integer> PHYSICAL_LINE_START = new Property<>("physicalLineStart", Integer.class);
    public static final Property<Integer> PRESUMED_LINE_START = new Property<>("presumedLineStart", Integer.class);

    private PresumedLocations() { }

    /**
     * Maps a position relative to a translation unit or to the include directive that entered its source.
     * A column and UTF-16 offset retain their physical values.
     */
    public static Position position(final Graph graph, final Node occurrence, final Position physical) {
        int physicalStart = 0;
        int presumedStart = 0;
        for (final var edge : graph.edges(occurrence)) {
            if (edge.relation() != Relation.HAS_LINE_MAPPING) {
                continue;
            }
            final int start = graph.property(edge.node(), PHYSICAL_LINE_START).orElse(0);
            final int mapped = graph.property(edge.node(), PRESUMED_LINE_START).orElse(0);
            if (start > physicalStart && start <= physical.line() && mapped > 0) {
                physicalStart = start;
                presumedStart = mapped;
            }
        }
        if (physicalStart == 0) {
            return physical;
        }
        return new Position(presumedStart + (physical.line() - physicalStart), physical.column(), physical.offset());
    }

    /** Returns the presumed range for a located AST occurrence or preprocessing directive. */
    public static Optional<Fragment> fragment(final Graph graph, final Node node) {
        return node.fragment().map(physical -> {
            final Node occurrence = owner(graph, node);
            return occurrence == null ? physical : new Fragment(physical.source(),
                position(graph, occurrence, physical.begin()), position(graph, occurrence, physical.end()));
        });
    }

    private static Node owner(final Graph graph, final Node node) {
        // A nested include directive belongs to its including source, not to the file it enters.
        for (final var edge : graph.edges(node)) {
            if (edge.relation() == Relation.FROM_INCLUDE) {
                return edge.node();
            }
        }
        for (Node item = node; item != null; item = graph.parent(item).orElse(null)) {
            if (item instanceof TranslationUnit) {
                return item;
            }
        }
        return graph.incoming(node, Relation.HAS_DIRECTIVE).stream().findFirst().orElse(null);
    }
}
