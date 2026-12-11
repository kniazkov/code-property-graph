/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;

/**
 * A builder that creates nodes of a particular {@link Type}.
 */
public interface Builder {

    /**
     * Sets the source fragment for the node being built. A new builder has no fragment.
     *
     * @param fragment the non-null source fragment
     * @throws NullPointerException if the fragment is null
     */
    void setFragment(Fragment fragment);

    /**
     * Sets a property for the node being built.
     *
     * @param key the property key
     * @param value the non-null, immutable property value
     * @param <T> the value type
     * @return {@code true} if this builder accepted the key and value
     */
    <T> boolean setProperty(Property<T> key, T value);

    /**
     * Sets the child nodes with the given tag.
     *
     * <p>For a {@link Cardinality#LIST} child, an empty list is a valid value.
     * Implementations must reject invalid tags, cardinalities or child types.</p>
     *
     * @param tag   the child tag
     * @param nodes the child nodes
     * @return {@code true} if the builder accepted the children, {@code false} otherwise
     */
    boolean setChildren(String tag, List<Node> nodes);

    /**
     * Tells whether the builder is in a valid state and can produce a node.
     *
     * @return {@code true} if the builder can produce a node
     */
    boolean valid();

    /**
     * Creates a node.
     *
     * @return the created node
     * @throws IllegalStateException if the builder is not in a valid state
     */
    Node create();
}
