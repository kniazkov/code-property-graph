/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import java.util.Set;

/** Shared syntax descriptor for ordered prefix declarator operators. */
public final class DeclaratorOperatorType implements AbstractType {
    public static final DeclaratorOperatorType INSTANCE = new DeclaratorOperatorType();
    private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

    private DeclaratorOperatorType() { }
    @Override public String name() { return Identifiers.DECLARATOR_OPERATOR; }
    @Override public Set<AbstractType> parents() { return PARENTS; }
}
