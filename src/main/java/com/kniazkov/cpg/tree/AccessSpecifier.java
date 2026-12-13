/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Map;
import java.util.Objects;

/**
 * A written access specifier, independent of where the source language places it.
 *
 * <p>Ownership and scope belong to concrete syntax: a section label affects following
 * members, whereas a declaration modifier belongs to only that declaration.</p>
 */
public abstract class AccessSpecifier implements Node {

    private final AccessVisibility visibility;
    private final Map<Property<?>, Object> properties;

    protected AccessSpecifier(final AccessVisibility visibility) {
        this.visibility = Objects.requireNonNull(visibility, "visibility");
        // Keep the typed level in the tree API and its existing spelling on the wire.
        this.properties = Map.of(Properties.VISIBILITY, visibility.spelling());
    }

    /** Returns the explicitly written access level, not a resolved default. */
    public final AccessVisibility accessVisibility() {
        return visibility;
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }
}
