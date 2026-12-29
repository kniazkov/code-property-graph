/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import java.util.Set;

/** Shared syntax descriptor for ordered array and function suffixes. */
public final class DeclaratorSuffixType implements AbstractType {
    public static final DeclaratorSuffixType INSTANCE = new DeclaratorSuffixType();
    private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

    private DeclaratorSuffixType() { }

    @Override public String name() { return Identifiers.DECLARATOR_SUFFIX; }
    @Override public Set<AbstractType> parents() { return PARENTS; }
}
