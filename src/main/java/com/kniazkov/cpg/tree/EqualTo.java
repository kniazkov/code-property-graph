/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** An equality comparison. */
public final class EqualTo extends BinaryOperator {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.binary(Identifiers.EQUAL_TO, EqualTo::new);

    /** Creates an expression with its source range and ordered operands. */
    public EqualTo(final Fragment fragment, final Expression left, final Expression right) {
        super(fragment, left, right);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
