/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Map;

/** A written continue statement, before its loop target is determined. */
public final class Continue extends ControlStatement {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new ControlStatementType(Identifiers.CONTINUE,
        (fragment, nodes) -> new Continue(fragment));

    /** Creates a continue statement with its source range. */
    public Continue(final Fragment fragment) {
        super(fragment, Map.of());
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
