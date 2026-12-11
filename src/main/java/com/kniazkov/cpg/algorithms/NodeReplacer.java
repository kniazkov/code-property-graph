/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Replaces selected nodes of a tree with other nodes.
 *
 * <p>Because nodes are immutable, subtrees that contain no replaced nodes are
 * returned unchanged and are shared between the old and the new tree.</p>
 *
 * <p>If a replacement makes the tree impossible to assemble (for example, a
 * child slot that expects an expression receives a node of an incompatible
 * type), the whole operation fails and returns an empty {@link Optional}.</p>
 */
public final class NodeReplacer {

    private static <T> boolean copyProperty(
        final Builder builder, final Property<T> key, final Object value
    ) {
        return builder.setProperty(key, key.valueType().cast(value));
    }

    private NodeReplacer() {
    }

    /**
     * Returns a new tree in which the given nodes are replaced.
     *
     * @param root         the root of the original tree
     * @param replacements a map from original nodes to their replacements
     * @return the root of the resulting tree, or an empty {@link Optional} if
     *         the tree cannot be assembled
     */
    public static Optional<Node> replace(final Node root, final Map<Node, Node> replacements) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(replacements, "replacements");
        return replaceNode(root, replacements);
    }

    /**
     * Recursively rebuilds a node, replacing it or some of its descendants.
     *
     * @param node         the node to process
     * @param replacements the replacement map
     * @return the original node, a replacement, or a rebuilt node, or an empty
     *         {@link Optional} if the subtree cannot be assembled
     */
    private static Optional<Node> replaceNode(final Node node, final Map<Node, Node> replacements) {
        // If this exact node must be replaced, return the replacement and do
        // not descend into it: the replacement is used as-is.
        if (replacements.containsKey(node)) {
            return Optional.ofNullable(replacements.get(node));
        }

        // Leaf nodes declare no children, so nothing below them can change;
        // reuse the original instance.
        final Set<ChildDescriptor> descriptors = node.type().children();
        if (descriptors.isEmpty()) {
            return Optional.of(node);
        }

        // Rebuild the children of every declared tag, remembering whether any
        // of them actually changed.
        final Map<String, List<Node>> rebuilt = new LinkedHashMap<>();
        boolean changed = false;
        for (final ChildDescriptor descriptor : descriptors) {
            final String tag = descriptor.tag();
            final List<Node> oldChildren = node.children(tag);
            final List<Node> newChildren = new ArrayList<>(oldChildren.size());
            for (final Node child : oldChildren) {
                // Process each child recursively; unchanged children come back
                // by reference, which lets us detect real changes.
                final Optional<Node> newChild = replaceNode(child, replacements);
                // A failed descendant means the whole tree cannot be built.
                if (newChild.isEmpty()) {
                    return Optional.empty();
                }
                newChildren.add(newChild.get());
                if (newChild.get() != child) {
                    changed = true;
                }
            }
            rebuilt.put(tag, newChildren);
        }

        // If nothing below changed, share the whole original subtree.
        if (!changed) {
            return Optional.of(node);
        }

        // Otherwise create a new node of the same type, copying the fragment
        // and properties, and attach the rebuilt children.
        final Builder builder = node.type().builder();
        node.fragment().ifPresent(builder::setFragment);
        for (final Map.Entry<Property<?>, Object> property : node.properties().entrySet()) {
            // A property the type cannot represent also breaks the result.
            if (!copyProperty(builder, property.getKey(), property.getValue())) {
                return Optional.empty();
            }
        }
        for (final Map.Entry<String, List<Node>> entry : rebuilt.entrySet()) {
            // Here the type checks its child slots, rejecting incompatible
            // nodes such as a non-expression in an expression slot.
            if (!builder.setChildren(entry.getKey(), entry.getValue())) {
                return Optional.empty();
            }
        }
        // The builder may still be incomplete (for example, a required child
        // is missing), in which case no node can be produced.
        if (!builder.valid()) {
            return Optional.empty();
        }
        try {
            return Optional.of(builder.create());
        } catch (final IllegalStateException exception) {
            return Optional.empty();
        }
    }
}
