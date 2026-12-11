/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Builds a node with the same type, fragment and own properties and with new children.
 */
final class NodeAssembler {

    private NodeAssembler() {
    }

    /**
     * Copies the original node's metadata and attaches children by tag.
     *
     * @param node the original node
     * @param children the new children for each declared tag
     * @return the new node, or empty if its builder cannot assemble it
     */
    static Optional<Node> rebuild(final Node node, final Map<String, List<Node>> children) {
        final Builder builder = node.type().builder();
        node.fragment().ifPresent(builder::setFragment);
        for (final Map.Entry<Property<?>, Object> property : node.properties().entrySet()) {
            // A property the type cannot represent also breaks the result.
            if (!copyProperty(builder, property.getKey(), property.getValue())) {
                return Optional.empty();
            }
        }
        for (final Map.Entry<String, List<Node>> entry : children.entrySet()) {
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

    private static <T> boolean copyProperty(
        final Builder builder, final Property<T> key, final Object value
    ) {
        return builder.setProperty(key, key.valueType().cast(value));
    }
}
