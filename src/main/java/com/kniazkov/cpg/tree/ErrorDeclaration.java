/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;

/** A damaged declaration occupying its original place in a recovered translation unit. */
public final class ErrorDeclaration extends SyntaxError {
    public static final Type TYPE = locationDescriptor(Identifiers.ERROR_DECLARATION,
        DeclarationOccurrenceType.INSTANCE, ErrorDeclaration::new);

    /** The occupied physical span and the precise failure location may differ. */
    public ErrorDeclaration(final Fragment fragment, final String code, final List<String> parameters,
                            final ErrorLocation location) {
        super(fragment, code, parameters, List.of(), location);
    }

    @Override public Type type() { return TYPE; }
}
