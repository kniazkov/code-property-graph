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

/** An if statement with a required condition and then branch, and an optional else branch. */
public final class If extends ControlStatement {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new ControlStatementType(Identifiers.IF,
        (fragment, nodes) -> new If(fragment, (Expression) nodes[0], (Statement) nodes[1], (Statement) nodes[2]),
        Role.expression(Identifiers.CONDITION, false),
        Role.statement(Identifiers.THEN, false),
        Role.statement(Identifiers.ELSE, true));

    /** Creates an if statement preserving its written branches. */
    public If(final Fragment fragment, final Expression condition, final Statement thenBranch,
              final Statement elseBranch) {
        super(fragment, Map.of(Identifiers.CONDITION, List.of(condition), Identifiers.THEN, List.of(thenBranch),
            Identifiers.ELSE, optional(elseBranch)));
    }

    /** Returns the written condition. */
    public Expression condition() {
        return child(Identifiers.CONDITION, Expression.class).orElseThrow();
    }

    /** Returns the first substatement. */
    public Statement thenBranch() {
        return child(Identifiers.THEN, Statement.class).orElseThrow();
    }

    /** Returns the second substatement, if written. */
    public Optional<Statement> elseBranch() {
        return child(Identifiers.ELSE, Statement.class);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
