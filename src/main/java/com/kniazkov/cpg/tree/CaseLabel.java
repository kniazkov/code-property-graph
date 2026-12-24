/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.ControlStatementType.Role;
import java.util.List;
import java.util.Map;

/** A written case label and its substatement; the label introduces no lexical scope. */
public final class CaseLabel extends ControlStatement {

    public static final Type TYPE = new ControlStatementType(Identifiers.CASE_LABEL,
        (fragment, nodes) -> new CaseLabel(fragment, (Expression) nodes[0], (Statement) nodes[1]),
        Role.expression(Identifiers.EXPRESSION, false), Role.statement(Identifiers.BODY, false));

    public CaseLabel(final Fragment fragment, final Expression expression, final Statement body) {
        super(fragment, Map.of(Identifiers.EXPRESSION, List.of(expression), Identifiers.BODY, List.of(body)));
    }

    public Expression expression() {
        return child(Identifiers.EXPRESSION, Expression.class).orElseThrow();
    }

    public Statement body() {
        return child(Identifiers.BODY, Statement.class).orElseThrow();
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
