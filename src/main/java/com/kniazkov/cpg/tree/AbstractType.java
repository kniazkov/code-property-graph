/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Set;

/**
 * A type in the type hierarchy.
 *
 * <p>An abstract type only has a name and parent types. Concrete node types
 * extend it with {@link Type}.</p>
 */
public interface AbstractType {

    /**
     * Returns the name of this type.
     *
     * @return the type name
     */
    String name();

    /**
     * Returns the parent types of this type.
     *
     * <p>The returned set is immutable and may be empty.</p>
     *
     * @return an immutable set of parent types
     */
    Set<AbstractType> parents();
}
