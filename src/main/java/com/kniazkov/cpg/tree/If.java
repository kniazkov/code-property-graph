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
        (fragment, nodes) -> new If(fragment, (Expression) nodes[0], (Declaration) nodes[1],
            (AmbiguousCondition) nodes[4], (Statement) nodes[2], (Statement) nodes[3]),
        nodes -> validCondition((Expression) nodes[0], (Declaration) nodes[1], (AmbiguousCondition) nodes[4], false),
        Role.expression(Identifiers.CONDITION, true),
        Role.declaration(Identifiers.CONDITION_DECLARATION, true),
        Role.statement(Identifiers.THEN, false),
        Role.statement(Identifiers.ELSE, true),
        Role.conditionAmbiguity(Identifiers.CONDITION_AMBIGUITY));

    /** Creates an if statement preserving its written branches. */
    public If(final Fragment fragment, final Expression condition, final Statement thenBranch,
              final Statement elseBranch) {
        this(fragment, condition, null, null, thenBranch, elseBranch);
    }

    /** Constructs an if with a written declaration-condition. */
    public static If withDeclaration(final Fragment fragment, final Declaration declaration,
                                     final Statement thenBranch, final Statement elseBranch) {
        return new If(fragment, null, declaration, null, thenBranch, elseBranch);
    }

    public static If withAmbiguity(final Fragment fragment, final AmbiguousCondition ambiguity,
                                   final Statement thenBranch, final Statement elseBranch) {
        return new If(fragment, null, null, java.util.Objects.requireNonNull(ambiguity), thenBranch, elseBranch);
    }

    private If(final Fragment fragment, final Expression condition, final Declaration declaration,
               final AmbiguousCondition ambiguity, final Statement thenBranch, final Statement elseBranch) {
        super(fragment, Map.of(Identifiers.CONDITION, optional(condition),
            Identifiers.CONDITION_DECLARATION, optional(declaration), Identifiers.CONDITION_AMBIGUITY, optional(ambiguity), Identifiers.THEN, List.of(thenBranch),
            Identifiers.ELSE, optional(elseBranch)));
        if (!validCondition(condition, declaration, ambiguity, false)) {
            throw new IllegalArgumentException("An if requires one expression or initialized declaration condition");
        }
    }

    /** Returns an expression condition; declaration conditions use conditionDeclaration(). */
    public Expression condition() {
        return conditionExpression().orElseThrow(() -> new IllegalStateException("If has a non-expression condition"));
    }

    public Optional<Expression> conditionExpression() {
        return child(Identifiers.CONDITION, Expression.class);
    }

    /** Returns both unresolved alternatives, distinct from an omitted or committed condition. */
    public Optional<AmbiguousCondition> conditionAmbiguity() {
        return child(Identifiers.CONDITION_AMBIGUITY, AmbiguousCondition.class);
    }

    public Optional<Declaration> conditionDeclaration() {
        return child(Identifiers.CONDITION_DECLARATION, Declaration.class);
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
