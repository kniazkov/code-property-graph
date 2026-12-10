/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Set;

/**
 * The type of a {@link Node}.
 */
public interface Type {

    /**
     * Returns the name of this type.
     *
     * @return the type name
     */
    String name();

    /**
     * Returns the descriptors of all possible child nodes of this type.
     *
     * <p>The returned set is immutable and may be empty.</p>
     *
     * @return an immutable set of child descriptors
     */
    Set<ChildDescriptor> children();

    /**
     * Creates a builder suitable for nodes of this type.
     *
     * @return a builder for this type
     */
    Builder builder();
}
