/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Set;

/** The shared abstract graph type of a written access specifier. */
public final class AccessSpecifierType implements AbstractType {

    /** The singleton instance. */
    public static final AccessSpecifierType INSTANCE = new AccessSpecifierType();

    private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

    private AccessSpecifierType() {
    }

    @Override
    public String name() {
        return Identifiers.ACCESS_SPECIFIER;
    }

    @Override
    public Set<AbstractType> parents() {
        return PARENTS;
    }
}
