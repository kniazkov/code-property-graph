/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A node of the code property graph.
 *
 * <p>This interface is immutable: the state of a node cannot change after the
 * node has been created.</p>
 */
public interface Node {

    /**
     * Returns the type of this node.
     *
     * @return the node type
     */
    Type type();

    /**
     * Returns the source fragment covered by this node.
     *
     * <p>A range of zero length is still present. A node spanning multiple sources
     * has no single fragment; its children can still have their own fragments.</p>
     *
     * @return the source fragment, or empty if absent
     */
    Optional<Fragment> fragment();

    /**
     * Returns the properties of this node as an immutable map.
     *
     * <p>All values are non-null, immutable and match the Java class of their
     * property key. A node may have no properties.</p>
     *
     * @return an immutable map of property keys to values
     */
    Map<Property<?>, Object> properties();

    /**
     * Returns the value of one own property, if set.
     *
     * @param key the property key
     * @param <T> the value type
     * @return the typed value, or empty if absent
     */
    default <T> Optional<T> property(final Property<T> key) {
        Objects.requireNonNull(key, "key");
        return Optional.ofNullable(key.valueType().cast(properties().get(key)));
    }

    /**
     * Returns the child nodes with the given tag.
     *
     * <p>Returns an empty list if there are no children or no child with the
     * given tag.</p>
     *
     * @param tag the child tag
     * @return the matching child nodes, possibly empty
     */
    List<Node> children(String tag);
}
