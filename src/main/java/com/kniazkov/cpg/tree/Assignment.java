/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** A simple assignment with one target and one value. */
public final class Assignment extends BinaryOperator {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.binary(Identifiers.ASSIGNMENT, Assignment::new);

    /** Creates an expression with its source range and ordered operands. */
    public Assignment(final Fragment fragment, final Expression left, final Expression right) {
        super(fragment, left, right);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
