/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** An arithmetic negation expression. */
public final class Negation extends UnaryOperator {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.single(
        Identifiers.NEGATION, Identifiers.OPERAND, Negation::new);

    /** Creates an expression with its source range and operand. */
    public Negation(final Fragment fragment, final Expression operand) {
        super(fragment, operand);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
