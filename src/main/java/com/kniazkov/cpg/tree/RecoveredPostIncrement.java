/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** Written postfix increment retained only as syntax inside a recovered argument. */
public final class RecoveredPostIncrement extends UnaryOperator {
    public static final Type TYPE = FixedExpressionType.single(
        "recoveredPostIncrement", Identifiers.OPERAND, RecoveredPostIncrement::new);

    public RecoveredPostIncrement(final Fragment fragment, final Expression operand) {
        super(fragment, operand);
    }

    @Override public Type type() {
        return TYPE;
    }
}
