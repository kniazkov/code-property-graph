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
            (Declaration) nodes[2], (AmbiguousCondition) nodes[5], (Expression) nodes[3], (Statement) nodes[4]),
        nodes -> validCondition((Expression) nodes[1], (Declaration) nodes[2], (AmbiguousCondition) nodes[5], true),
        Role.statement(Identifiers.INITIALIZER, true),
        Role.expression(Identifiers.CONDITION, true),
        Role.declaration(Identifiers.CONDITION_DECLARATION, true),
        Role.expression(Identifiers.STEP, true),
        Role.statement(Identifiers.BODY, false),
        Role.conditionAmbiguity(Identifiers.CONDITION_AMBIGUITY));

    /** Creates a for statement. Any of the three header clauses may be absent. */
    public For(final Fragment fragment, final Statement initializer, final Expression condition,
               final Expression step, final Statement body) {
        this(fragment, initializer, condition, null, null, step, body);
    }

    /** Constructs a for statement with a written declaration-condition. */
    public static For withDeclaration(final Fragment fragment, final Statement initializer,
                                      final Declaration declaration, final Expression step, final Statement body) {
        return new For(fragment, initializer, null, java.util.Objects.requireNonNull(declaration), null, step, body);
    }

    public static For withAmbiguity(final Fragment fragment, final Statement initializer, final AmbiguousCondition ambiguity,
                                    final Expression step, final Statement body) {
        return new For(fragment, initializer, null, null, java.util.Objects.requireNonNull(ambiguity), step, body);
    }

    private For(final Fragment fragment, final Statement initializer, final Expression condition,
                final Declaration declaration, final AmbiguousCondition ambiguity, final Expression step, final Statement body) {
        super(fragment, Map.of(Identifiers.INITIALIZER, optional(initializer),
            Identifiers.CONDITION, optional(condition), Identifiers.CONDITION_DECLARATION, optional(declaration), Identifiers.CONDITION_AMBIGUITY, optional(ambiguity),
            Identifiers.STEP, optional(step), Identifiers.BODY, List.of(body)));
        if (!validCondition(condition, declaration, ambiguity, true)) {
            throw new IllegalArgumentException("A for condition cannot have both forms or an invalid declaration");
        }
    }

    /** Returns the written initializer statement, including its semicolon, if present. */
    public Optional<Statement> initializer() {
        return child(Identifiers.INITIALIZER, Statement.class);
    }

    /** Returns the expression condition; empty also for a declaration condition. */
    public Optional<Expression> condition() {
        return child(Identifiers.CONDITION, Expression.class);
    }

    /** Returns both unresolved alternatives, distinct from an omitted or committed condition. */
    public Optional<AmbiguousCondition> conditionAmbiguity() {
        return child(Identifiers.CONDITION_AMBIGUITY, AmbiguousCondition.class);
    }

    public Optional<Declaration> conditionDeclaration() {
        return child(Identifiers.CONDITION_DECLARATION, Declaration.class);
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
