/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Collections;
import java.util.Set;

/**
 * The abstract type of an expression.
 *
 * <p>Concrete expression types, such as {@link Addition}, provide their own
 * builders. This type cannot be instantiated directly.</p>
 */
final class ExpressionType implements Type {

    /**
     * The singleton instance.
     */
    static final ExpressionType INSTANCE = new ExpressionType();

    private ExpressionType() {
    }

    @Override
    public String name() {
        return "expression";
    }

    @Override
    public Set<ChildDescriptor> children() {
        return Collections.emptySet();
    }

    @Override
    public Builder builder() {
        throw new UnsupportedOperationException("Cannot build an abstract expression");
    }
}
