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
    public static final Type TYPE = aliasDescriptor(Identifiers.ERROR_STATEMENT, StatementType.INSTANCE, ErrorStatement::new);

    /** Creates an error with its physical range, code and ordered parameters. */
    public ErrorStatement(final Fragment fragment, final String code, final List<String> parameters) {
        this(fragment, code, parameters, null);
    }

    /** Retains the complete recovered statement and optional narrower failure site. */
    public ErrorStatement(final Fragment fragment, final String code, final List<String> parameters,
                          final ErrorLocation location) {
        this(fragment, code, parameters, location, null);
    }

    /** Keeps a rejected bare named header without declaring its name. */
    public ErrorStatement(final Fragment fragment, final String code, final List<String> parameters,
                            final ErrorLocation location, final RejectedAliasHeader header) {
        super(fragment, code, parameters, location, header);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
