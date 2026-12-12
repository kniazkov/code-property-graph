/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;

/** A syntax error occupying the place of a statement in the partial tree. */
public final class ErrorStatement extends SyntaxError implements Statement {

    /** The shared syntax type of this node. */
    public static final Type TYPE = descriptor(Identifiers.ERROR_STATEMENT, StatementType.INSTANCE, ErrorStatement::new);

    /** Creates an error with its physical range, code and ordered parameters. */
    public ErrorStatement(final Fragment fragment, final String code, final List<String> parameters) {
        super(fragment, code, parameters);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
