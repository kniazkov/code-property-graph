/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;

/** One malformed or missing init-declarator, without inventing a declared name. */
public final class ErrorDeclarator extends SyntaxError {
    public static final Type TYPE = locationDescriptor(Identifiers.ERROR_DECLARATOR,
        InitDeclaratorOccurrenceType.INSTANCE, ErrorDeclarator::new);

    public ErrorDeclarator(final Fragment fragment, final String code, final List<String> parameters,
                           final ErrorLocation location) {
        super(fragment, code, parameters, List.of(), location);
    }

    @Override public Type type() { return TYPE; }
}
