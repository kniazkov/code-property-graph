/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.ControlStatementType.Role;
import java.util.List;
import java.util.Map;

/** A written default label; it does not introduce a lexical scope. */
public final class DefaultLabel extends ControlStatement {

    public static final Type TYPE = new ControlStatementType(Identifiers.DEFAULT_LABEL,
        (fragment, nodes) -> new DefaultLabel(fragment, (Statement) nodes[0]),
        Role.statement(Identifiers.BODY, false));

    public DefaultLabel(final Fragment fragment, final Statement body) {
        super(fragment, Map.of(Identifiers.BODY, List.of(body)));
    }

    public Statement body() {
        return child(Identifiers.BODY, Statement.class).orElseThrow();
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
