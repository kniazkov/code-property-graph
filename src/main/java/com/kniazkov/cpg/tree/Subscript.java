/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

/** A written index operation. Left and right retain source order even for 1[a]. */
public final class Subscript extends BinaryOperator {
    public static final Type TYPE = FixedExpressionType.binary(Identifiers.SUBSCRIPT, Subscript::new);

    public Subscript(final Fragment fragment, final Expression left, final Expression right) {
        super(fragment, left, right);
    }

    @Override public Type type() { return TYPE; }
}
