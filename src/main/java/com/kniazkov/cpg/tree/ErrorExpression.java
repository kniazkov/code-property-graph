/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;

/** A syntax error occupying the place of an expression in the partial tree. */
public final class ErrorExpression extends SyntaxError implements Expression {

    /** The shared syntax type of this node. */
    public static final Type TYPE = descriptor(Identifiers.ERROR_EXPRESSION, ExpressionType.INSTANCE, true, ErrorExpression::new);

    /** Creates an error with its physical range, code and ordered parameters. */
    public ErrorExpression(final Fragment fragment, final String code, final List<String> parameters) {
        super(fragment, code, parameters);
    }

    /** Recovered argument syntax is retained for name lookup, not evaluated. */
    public ErrorExpression(final Fragment fragment, final String code, final List<String> parameters,
                           final List<Expression> recovered) {
        super(fragment, code, parameters, recovered);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
