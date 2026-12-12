/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** An explicitly parenthesized expression; its range includes both parentheses. */
public final class Grouping extends SingleOperandExpression {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.single(
        Identifiers.GROUPING, Identifiers.EXPRESSION, Grouping::new);

    /** Creates a group with its full source range and its inner expression. */
    public Grouping(final Fragment fragment, final Expression expression) {
        super(fragment, Identifiers.EXPRESSION, expression);
    }

    /** Returns the expression inside the parentheses. */
    public Expression expression() {
        return child();
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
