/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** A prefix increment expression. */
public final class PreIncrement extends UnaryOperator {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.single(
        Identifiers.PRE_INCREMENT, Identifiers.OPERAND, PreIncrement::new);

    /** Creates an expression with its source range and operand. */
    public PreIncrement(final Fragment fragment, final Expression operand) {
        super(fragment, operand);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
