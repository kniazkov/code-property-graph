/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Node;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Explicitly copies a syntax tree, giving each occurrence a distinct node.
 */
public final class TreeCloner {

    private TreeCloner() {
    }

    /**
     * Deeply copies the tree through the node types' builders.
     *
     * <p>Shared subtrees are copied separately for each occurrence. Immutable source
     * fragments and own property values are preserved. Graph edges and analysis
     * properties are not copied.</p>
     *
     * @param root the root of the original tree
     * @return the root of the new tree
     * @throws IllegalArgumentException if the input contains a cycle or cannot be rebuilt
     */
    public static Node clone(final Node root) {
        Objects.requireNonNull(root, "root");
        return cloneNode(root, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    private static Node cloneNode(final Node node, final Set<Node> ancestors) {
        if (!ancestors.add(node)) {
            throw new IllegalArgumentException("Cycle at node type: " + node.type().name());
        }
        try {
            final Set<ChildDescriptor> descriptors = node.type().children();
            if (descriptors.isEmpty()) {
                return rebuild(node, Collections.emptyMap());
            }
            final Map<String, List<Node>> children = new LinkedHashMap<>();
            for (final ChildDescriptor descriptor : descriptors) {
                final String tag = descriptor.tag();
                final List<Node> originals = node.children(tag);
                final List<Node> copies = new ArrayList<>(originals.size());
                for (final Node child : originals) {
                    copies.add(cloneNode(child, ancestors));
                }
                children.put(tag, copies);
            }
            return rebuild(node, children);
        } finally {
            ancestors.remove(node);
        }
    }

    private static Node rebuild(final Node node, final Map<String, List<Node>> children) {
        return NodeAssembler.rebuild(node, children).orElseThrow(
            () -> new IllegalArgumentException("Cannot rebuild node type: " + node.type().name())
        );
    }
}
