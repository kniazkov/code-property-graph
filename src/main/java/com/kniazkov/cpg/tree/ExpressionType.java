/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Set;

/**
 * The abstract type of an expression.
 *
 * <p>Concrete expression types, such as {@link Addition}, provide their own
 * builders.</p>
 */
public final class ExpressionType implements AbstractType {

    /**
     * The singleton instance.
     */
    public static final ExpressionType INSTANCE = new ExpressionType();

    private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

    private ExpressionType() {
    }

    @Override
    public String name() {
        return Identifiers.EXPRESSION;
    }

    @Override
    public Set<AbstractType> parents() {
        return PARENTS;
    }
}
