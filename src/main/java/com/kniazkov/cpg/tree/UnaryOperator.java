/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** A unary operator expression with one required operand. */
public abstract class UnaryOperator extends SingleOperandExpression {

    /** Creates an operator node covering the operator token and its operand. */
    protected UnaryOperator(final Fragment fragment, final Expression operand) {
        super(fragment, Identifiers.OPERAND, operand);
    }

    /** Returns the operand. */
    public final Expression operand() {
        return child();
    }
}
