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
import java.util.Optional;

/**
 * An abstract binary operator expression with a left and a right operand.
 */
public abstract class BinaryOperator implements Expression {

    private static final Map<String, String> NO_PROPERTIES = Collections.emptyMap();
    private static final List<Node> NO_CHILDREN = Collections.emptyList();

    private final Optional<Fragment> fragment;
    private final Expression left;
    private final Expression right;
    private final List<Node> leftChildren;
    private final List<Node> rightChildren;

    /**
     * Creates a binary operator expression.
     *
     * @param fragment the optional source fragment
     * @param left     the left operand
     * @param right    the right operand
     */
    protected BinaryOperator(final Optional<Fragment> fragment, final Expression left, final Expression right) {
        this.fragment = Objects.requireNonNull(fragment, "fragment");
        this.left = Objects.requireNonNull(left, "left");
        this.right = Objects.requireNonNull(right, "right");
        this.leftChildren = List.of(left);
        this.rightChildren = List.of(right);
    }

    @Override
    public Optional<Fragment> fragment() {
        return fragment;
    }

    @Override
    public Map<String, String> properties() {
        return NO_PROPERTIES;
    }

    @Override
    public List<Node> children(final String tag) {
        if ("left".equals(tag)) {
            return leftChildren;
        }
        if ("right".equals(tag)) {
            return rightChildren;
        }
        return NO_CHILDREN;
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
