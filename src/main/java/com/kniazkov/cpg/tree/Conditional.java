/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A conditional expression with a condition and two syntactic alternatives. */
public final class Conditional implements Expression {

    /** The shared syntax type of this node. */
    public static final Type TYPE = FixedExpressionType.ternary(
        Identifiers.CONDITIONAL, Identifiers.CONDITION, Identifiers.WHEN_TRUE, Identifiers.WHEN_FALSE,
        Conditional::new);

    private final Fragment fragment;
    private final List<Node> condition;
    private final List<Node> whenTrue;
    private final List<Node> whenFalse;

    /** Creates an expression with its overall source range and three required children. */
    public Conditional(final Fragment fragment, final Expression condition,
                       final Expression whenTrue, final Expression whenFalse) {
        this.fragment = fragment;
        this.condition = List.of(condition);
        this.whenTrue = List.of(whenTrue);
        this.whenFalse = List.of(whenFalse);
    }

    /** Returns the condition. */
    public Expression condition() {
        return (Expression) condition.getFirst();
    }

    /** Returns the alternative following the question mark. */
    public Expression whenTrue() {
        return (Expression) whenTrue.getFirst();
    }

    /** Returns the alternative following the colon. */
    public Expression whenFalse() {
        return (Expression) whenFalse.getFirst();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return Collections.emptyMap();
    }

    @Override
    public List<Node> children(final String tag) {
        if (Identifiers.CONDITION.equals(tag)) {
            return condition;
        }
        if (Identifiers.WHEN_TRUE.equals(tag)) {
            return whenTrue;
        }
        if (Identifiers.WHEN_FALSE.equals(tag)) {
            return whenFalse;
        }
        return Collections.emptyList();
    }
}
