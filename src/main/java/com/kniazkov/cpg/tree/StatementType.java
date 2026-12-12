/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Set;

/**
 * The abstract type of a statement.
 *
 * <p>Concrete statement types, such as {@link Declaration}, provide their own
 * builders.</p>
 */
public final class StatementType implements AbstractType {

    /**
     * The singleton instance.
     */
    public static final StatementType INSTANCE = new StatementType();

    private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

    private StatementType() {
    }

    @Override
    public String name() {
        return Identifiers.STATEMENT;
    }

    @Override
    public Set<AbstractType> parents() {
        return PARENTS;
    }
}
