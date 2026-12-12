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

/** A for statement preserving its written clauses separately from control-flow semantics. */
public final class For extends ControlStatement {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new ControlStatementType(Identifiers.FOR,
        (fragment, nodes) -> new For(fragment, (Statement) nodes[0], (Expression) nodes[1],
            (Expression) nodes[2], (Statement) nodes[3]),
        Role.statement(Identifiers.INITIALIZER, true),
        Role.expression(Identifiers.CONDITION, true),
        Role.expression(Identifiers.STEP, true),
        Role.statement(Identifiers.BODY, false));

    /** Creates a for statement. Any of the three header clauses may be absent. */
    public For(final Fragment fragment, final Statement initializer, final Expression condition,
               final Expression step, final Statement body) {
        super(fragment, Map.of(Identifiers.INITIALIZER, optional(initializer),
            Identifiers.CONDITION, optional(condition), Identifiers.STEP, optional(step),
            Identifiers.BODY, List.of(body)));
    }

    /** Returns the written initializer statement, including its semicolon, if present. */
    public Optional<Statement> initializer() {
        return child(Identifiers.INITIALIZER, Statement.class);
    }

    /** Returns the written condition without inventing a node for an omitted clause. */
    public Optional<Expression> condition() {
        return child(Identifiers.CONDITION, Expression.class);
    }

    /** Returns the written iteration expression, if present. */
    public Optional<Expression> step() {
        return child(Identifiers.STEP, Expression.class);
    }

    /** Returns the body as written, with no implicit block. */
    public Statement body() {
        return child(Identifiers.BODY, Statement.class).orElseThrow();
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
