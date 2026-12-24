/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** A written unary address-of expression, before resolving the addressed entity. */
public final class AddressOf extends UnaryOperator {
    public static final Type TYPE = FixedExpressionType.single(Identifiers.ADDRESS_OF, Identifiers.OPERAND, AddressOf::new);

    public AddressOf(final Fragment fragment, final Expression operand) {
        super(fragment, operand);
    }

    @Override public Type type() { return TYPE; }
}
