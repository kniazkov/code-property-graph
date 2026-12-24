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
    public static final Type TYPE = recoveryDescriptor(Identifiers.ERROR_EXPRESSION, ExpressionType.INSTANCE, ErrorExpression::new);

    /** Creates an error with its physical range, code and ordered parameters. */
    public ErrorExpression(final Fragment fragment, final String code, final List<String> parameters) {
        super(fragment, code, parameters);
    }

    /** Recovered argument syntax is retained for name lookup, not evaluated. */
    public ErrorExpression(final Fragment fragment, final String code, final List<String> parameters,
                           final List<Expression> recovered) {
        super(fragment, code, parameters, recovered);
    }

    /** Anchors discarded written arguments at the actual emitted macro-error placeholder. */
    public ErrorExpression(final Fragment fragment, final String code, final List<String> parameters,
                           final List<Expression> recovered, final Integer recoveryOrdinal) {
        super(fragment, code, parameters, recovered, null, recoveryOrdinal);
    }

    /** Also retains a separately consumed physical recovery range, if one exists. */
    public ErrorExpression(final Fragment fragment, final String code, final List<String> parameters,
                           final List<Expression> recovered, final ErrorLocation location, final Integer recoveryOrdinal,
                           final ErrorLocation recoveryRange) {
        super(fragment, code, parameters, recovered, location, recoveryOrdinal, recoveryRange);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
