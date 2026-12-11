/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Collections;
import java.util.Objects;
import java.util.Set;

/**
 * A concrete node type that describes children and own properties and builds nodes.
 */
public interface Type extends AbstractType {

    /**
     * Returns the descriptors of all possible child nodes of this type.
     *
     * <p>The returned set is immutable and may be empty.</p>
     *
     * @return an immutable set of child descriptors
     */
    Set<ChildDescriptor> children();

    /**
     * Returns an immutable set of the own properties that this type can hold.
     * Each name is unique within this type, even if a value is absent.
     *
     * @return the property keys, possibly empty
     */
    default Set<Property<?>> properties() {
        return Collections.emptySet();
    }

    /**
     * Tells whether this type is the given type or one of its subtypes.
     *
     * @param type the type to test against
     * @return {@code true} if this type equals {@code type} or is derived from it
     */
    default boolean isSubtypeOf(final AbstractType type) {
        Objects.requireNonNull(type, "type");
        return isSubtype(this, type);
    }

    /**
     * Recursively checks the type hierarchy.
     *
     * @param candidate the type being tested
     * @param target    the type to test against
     * @return {@code true} if {@code candidate} equals {@code target} or has it
     *         among its ancestors
     */
    private static boolean isSubtype(final AbstractType candidate, final AbstractType target) {
        if (candidate.equals(target)) {
            return true;
        }
        for (final AbstractType parent : candidate.parents()) {
            if (isSubtype(parent, target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Creates a builder suitable for nodes of this type.
     *
     * @return a builder for this type
     */
    Builder builder();
}
