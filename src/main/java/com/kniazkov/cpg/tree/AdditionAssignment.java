/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** A compound addition assignment with a single occurrence of its target. */
public final class AdditionAssignment extends BinaryOperator {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.binary(Identifiers.ADDITION_ASSIGNMENT, AdditionAssignment::new);

    /** Creates an expression with its source range and ordered operands. */
    public AdditionAssignment(final Fragment fragment, final Expression left, final Expression right) {
        super(fragment, left, right);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
