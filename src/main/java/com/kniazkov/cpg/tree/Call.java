/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A call expression with source-ordered arguments. Target resolution is a separate analysis. */
public abstract class Call implements Expression {

    private final Fragment fragment;
    private final List<Expression> arguments;
    private final List<Node> argumentNodes;

    protected Call(final Fragment fragment, final List<? extends Expression> arguments) {
        this.fragment = fragment;
        this.arguments = List.copyOf(arguments);
        this.argumentNodes = List.copyOf(this.arguments);
    }

    /** Returns the immutable arguments in source order, not an evaluation order. */
    public final List<Expression> arguments() {
        return arguments;
    }

    @Override
    public final Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return Map.of();
    }

    @Override
    public List<Node> children(final String tag) {
        return Identifiers.ARGUMENT.equals(tag) ? argumentNodes : List.of();
    }
}
