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

/** Shared storage for expressions with a single required expression child. */
abstract class SingleOperandExpression implements Expression {

    private final Fragment fragment;
    private final List<Node> children;
    private final String role;

    SingleOperandExpression(final Fragment fragment, final String role, final Expression child) {
        this.fragment = fragment;
        this.children = List.of(child);
        this.role = role;
    }

    final Expression child() {
        return (Expression) children.getFirst();
    }

    @Override
    public final Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    @Override
    public final Map<Property<?>, Object> properties() {
        return Collections.emptyMap();
    }

    @Override
    public final List<Node> children(final String tag) {
        return role.equals(tag) ? children : Collections.emptyList();
    }
}
