/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * An abstract binary operator expression with a left and a right operand.
 */
public abstract class BinaryOperator implements Expression {

    private final Fragment fragment;
    private final Expression left;
    private final Expression right;

    /**
     * Creates a binary operator expression.
     *
     * @param fragment the source fragment
     * @param left     the left operand
     * @param right    the right operand
     */
    protected BinaryOperator(final Fragment fragment, final Expression left, final Expression right) {
        this.fragment = Objects.requireNonNull(fragment, "fragment");
        this.left = Objects.requireNonNull(left, "left");
        this.right = Objects.requireNonNull(right, "right");
    }

    @Override
    public Fragment fragment() {
        return fragment;
    }

    @Override
    public Map<String, String> properties() {
        return Collections.emptyMap();
    }

    @Override
    public List<Node> children(final String tag) {
        if ("left".equals(tag)) {
            return List.of(left);
        }
        if ("right".equals(tag)) {
            return List.of(right);
        }
        return List.of();
    }

    /**
     * Returns the left operand.
     *
     * @return the left operand
     */
    public Expression left() {
        return left;
    }

    /**
     * Returns the right operand.
     *
     * @return the right operand
     */
    public Expression right() {
        return right;
    }
}
