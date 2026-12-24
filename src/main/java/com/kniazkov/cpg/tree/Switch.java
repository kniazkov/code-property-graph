/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.ControlStatementType.Role;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A switch statement with a required written condition and body. */
public final class Switch extends ControlStatement {

    /** Expression and initialized declaration conditions are mutually exclusive. */
    public static final Type TYPE = new ControlStatementType(Identifiers.SWITCH,
        (fragment, nodes) -> new Switch(fragment, (Expression) nodes[0], (Declaration) nodes[1], (Statement) nodes[2]),
        nodes -> (nodes[0] == null) != (nodes[1] == null) && validConditionDeclaration((Declaration) nodes[1]),
        Role.expression(Identifiers.CONDITION, true),
        Role.declaration(Identifiers.CONDITION_DECLARATION, true),
        Role.statement(Identifiers.BODY, false));

    public Switch(final Fragment fragment, final Expression condition, final Statement body) {
        this(fragment, condition, null, body);
    }

    public static Switch withDeclaration(final Fragment fragment, final Declaration declaration, final Statement body) {
        return new Switch(fragment, null, declaration, body);
    }

    private Switch(final Fragment fragment, final Expression condition, final Declaration declaration, final Statement body) {
        super(fragment, Map.of(Identifiers.CONDITION, optional(condition),
            Identifiers.CONDITION_DECLARATION, optional(declaration), Identifiers.BODY, List.of(body)));
        if ((condition == null) == (declaration == null) || !validConditionDeclaration(declaration)) {
            throw new IllegalArgumentException("A switch requires one expression or initialized declaration condition");
        }
    }

    /** Returns the expression condition, if the condition is not a declaration. */
    public Optional<Expression> conditionExpression() {
        return child(Identifiers.CONDITION, Expression.class);
    }

    /** Returns the initialized declaration condition, if written. */
    public Optional<Declaration> conditionDeclaration() {
        return child(Identifiers.CONDITION_DECLARATION, Declaration.class);
    }

    public Statement body() {
        return child(Identifiers.BODY, Statement.class).orElseThrow();
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
