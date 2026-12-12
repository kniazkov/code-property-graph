/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** A dereference expression, before any operand type check. */
public final class Dereference extends UnaryOperator {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.single(
        Identifiers.DEREFERENCE, Identifiers.OPERAND, Dereference::new);

    /** Creates an expression with its source range and operand. */
    public Dereference(final Fragment fragment, final Expression operand) {
        super(fragment, operand);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
