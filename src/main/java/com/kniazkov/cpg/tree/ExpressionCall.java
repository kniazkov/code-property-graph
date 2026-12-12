/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;

/** A call written with an expression as its callee. */
public final class ExpressionCall extends Call {

    /** The shared syntax type of this node. */
    public static final Type TYPE = PostfixType.EXPRESSION_CALL;

    private final List<Node> callee;

    /** Creates a call with the written callee expression and ordered arguments. */
    public ExpressionCall(final Fragment fragment, final Expression callee,
                          final List<? extends Expression> arguments) {
        super(fragment, arguments);
        this.callee = List.of(callee);
    }

    /** Returns the callee expression, including any explicit grouping. */
    public Expression callee() {
        return (Expression) callee.getFirst();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public List<Node> children(final String tag) {
        return Identifiers.CALLEE.equals(tag) ? callee : super.children(tag);
    }
}
