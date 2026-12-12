/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** A less-than-or-equal comparison. */
public final class LessThanOrEqual extends BinaryOperator {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.binary(Identifiers.LESS_THAN_OR_EQUAL, LessThanOrEqual::new);

    /** Creates an expression with its source range and ordered operands. */
    public LessThanOrEqual(final Fragment fragment, final Expression left, final Expression right) {
        super(fragment, left, right);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
