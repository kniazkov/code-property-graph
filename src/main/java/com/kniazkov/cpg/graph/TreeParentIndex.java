/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Node;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * An identity index of structural parents within one graph's root tree.
 */
final class TreeParentIndex {

    private final Map<Node, Node> parents = new IdentityHashMap<>();
    private final Set<Node> nodes = Collections.unmodifiableSet(parents.keySet());

    TreeParentIndex(final Node root) {
        final Map<Node, Position> seen = new IdentityHashMap<>();
        final Deque<Position> pending = new ArrayDeque<>();
        pending.push(new Position(root, null, null, 0));
        while (!pending.isEmpty()) {
            final Position current = pending.pop();
            final Position previous = seen.putIfAbsent(current.node(), current);
            if (previous != null) {
                final String problem = current.descendsFrom(previous)
                    ? "Cycle in the root tree" : "Repeated node in the root tree";
                throw new IllegalArgumentException(
                    problem + ": " + previous.path() + " and " + current.path()
                );
            }
            parents.put(current.node(), current.parent() == null ? null : current.parent().node());
            for (final ChildDescriptor descriptor : current.node().type().children()) {
                final String tag = descriptor.tag();
                final List<Node> children = current.node().children(tag);
                final ListIterator<Node> reverse = children.listIterator(children.size());
                while (reverse.hasPrevious()) {
                    final int index = reverse.previousIndex();
                    pending.push(new Position(reverse.previous(), current, tag, index));
                }
            }
        }
    }

    Set<Node> nodes() {
        return nodes;
    }

    Optional<Node> parent(final Node node) {
        return Optional.ofNullable(parents.get(node));
    }

    /**
     * Linked path components; full paths are formatted only when validation fails.
     */
    private record Position(Node node, Position parent, String tag, int index) {

        private boolean descendsFrom(final Position ancestor) {
            for (Position step = parent; step != null; step = step.parent) {
                if (step == ancestor) {
                    return true;
                }
            }
            return false;
        }

        private String path() {
            final Deque<String> components = new ArrayDeque<>();
            for (Position step = this; step.parent != null; step = step.parent) {
                components.push(step.tag + "[" + step.index + "]");
            }
            components.push("root");
            return String.join("/", components);
        }
    }
}
