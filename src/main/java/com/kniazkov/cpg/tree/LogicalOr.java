/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** A logical disjunction before control-flow analysis. */
public final class LogicalOr extends BinaryOperator {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.binary(Identifiers.LOGICAL_OR, LogicalOr::new);

    /** Creates an expression with its source range and ordered operands. */
    public LogicalOr(final Fragment fragment, final Expression left, final Expression right) {
        super(fragment, left, right);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
