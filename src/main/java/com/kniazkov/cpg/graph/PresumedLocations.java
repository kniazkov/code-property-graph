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
import com.kniazkov.cpg.tree.Source;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.Optional;

/** Reads #line checkpoints without changing physical source identity or coordinates. */
public final class PresumedLocations {
    public static final Property<Integer> PHYSICAL_LINE_START = new Property<>("physicalLineStart", Integer.class);
    public static final Property<Integer> PRESUMED_LINE_START = new Property<>("presumedLineStart", Integer.class);
    public static final Property<String> PRESUMED_SOURCE_NAME = new Property<>("presumedSourceName", String.class);

    private PresumedLocations() { }

    /** One display location; the offset and column remain physical. */
    public record Location(String sourceName, Position position) { }

    /** Maps a position relative to a unit or the include directive that entered its source. */
    public static Position position(final Graph graph, final Node occurrence, final Position physical) {
        return resolve(graph, occurrence, physical, "").position();
    }

    /** Maps an endpoint of a located AST or diagnostic occurrence. */
    public static Location location(final Graph graph, final Node node, final Position physical) {
        final var physicalName = node.fragment().map(range -> range.source().name()).orElse("");
        final Node occurrence = owner(graph, node);
        return occurrence == null ? new Location(physicalName, physical) : resolve(graph, occurrence, physical, physicalName);
    }

    /** The presumed range displays the name in effect at its beginning. */
    public static Optional<Fragment> fragment(final Graph graph, final Node node) {
        return node.fragment().map(physical -> {
            final var begin = location(graph, node, physical.begin());
            final var end = location(graph, node, physical.end());
            final Source source = begin.sourceName().equals(physical.source().name()) ? physical.source()
                : new DisplaySource(begin.sourceName(), physical.source());
            return new Fragment(source, begin.position(), end.position());
        });
    }

    private static Location resolve(final Graph graph, final Node occurrence, final Position physical,
                                    final String physicalName) {
        int physicalStart = 0;
        int presumedStart = 0;
        int lastNamedStart = 0;
        String presumedName = physicalName;
        for (final var edge : graph.edges(occurrence)) {
            if (edge.relation() != Relation.HAS_LINE_MAPPING) {
                continue;
            }
            final int start = graph.property(edge.node(), PHYSICAL_LINE_START).orElse(0);
            final int mapped = graph.property(edge.node(), PRESUMED_LINE_START).orElse(0);
            if (start <= physical.line() && mapped > 0) {
                if (start > physicalStart) {
                    physicalStart = start;
                    presumedStart = mapped;
                }
                // Numeric-only checkpoints do not replace the last named checkpoint.
                final var name = graph.property(edge.node(), PRESUMED_SOURCE_NAME);
                if (name.isPresent() && start > lastNamedStart) {
                    lastNamedStart = start;
                    presumedName = name.orElseThrow();
                }
            }
        }
        final var position = physicalStart == 0 ? physical
            : new Position(presumedStart + (physical.line() - physicalStart), physical.column(), physical.offset());
        return new Location(presumedName, position);
    }

    private static Node owner(final Graph graph, final Node node) {
        final var direct = directOwner(graph, node);
        if (direct != null) {
            return direct;
        }
        for (final var attached : graph.incoming(node, Relation.HAS_DIAGNOSTIC)) {
            final var owner = directOwner(graph, attached);
            if (owner != null) {
                return owner;
            }
        }
        return null;
    }

    private static Node directOwner(final Graph graph, final Node node) {
        // The directive itself belongs to the including source, not to the file it enters.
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

    private record DisplaySource(String name, Source physical) implements Source {
        @Override
        public String text(final Fragment fragment) {
            if (fragment.source() != this) {
                throw new IllegalArgumentException("fragment belongs to another source");
            }
            return physical.text(new Fragment(physical, fragment.begin(), fragment.end()));
        }
    }
}
