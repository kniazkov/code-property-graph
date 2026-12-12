/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * An addition expression.
 */
public final class Addition extends BinaryOperator {

    /**
     * The type of an addition expression.
     */
    public static final Type TYPE = new AdditionType();

    /**
     * Creates an addition expression.
     *
     * @param fragment the source fragment, or {@code null} if absent
     * @param left     the left operand
     * @param right    the right operand
     */
    public Addition(final Fragment fragment, final Expression left, final Expression right) {
        super(fragment, left, right);
    }

    @Override
    public Type type() {
        return TYPE;
    }

    /**
     * The type descriptor of an addition expression.
     */
    private static final class AdditionType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(ExpressionType.INSTANCE, Identifiers.LEFT)
            .required(ExpressionType.INSTANCE, Identifiers.RIGHT)
            .create();

        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);

        @Override
        public String name() {
            return Identifiers.ADDITION;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new AdditionBuilder();
        }
    }

    /**
     * Builds an addition expression.
     */
    public static final class AdditionBuilder implements Builder {

        private Fragment fragment;
        private Expression left;
        private Expression right;

        /**
         * Sets the left operand.
         *
         * @param left the left operand
         * @return this builder
         */
        public AdditionBuilder setLeft(final Expression left) {
            this.left = Objects.requireNonNull(left, "left");
            return this;
        }

        /**
         * Sets the right operand.
         *
         * @param right the right operand
         * @return this builder
         */
        public AdditionBuilder setRight(final Expression right) {
            this.right = Objects.requireNonNull(right, "right");
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            return false;
        }

        @Override
        public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!Identifiers.LEFT.equals(tag) && !Identifiers.RIGHT.equals(tag)) {
                return false;
            }
            if (nodes.size() != 1) {
                return false;
            }
            if (!(nodes.get(0) instanceof Expression expression)) {
                return false;
            }
            if (Identifiers.LEFT.equals(tag)) {
                left = expression;
            } else {
                right = expression;
            }
            return true;
        }

        @Override
        public boolean valid() {
            return left != null && right != null;
        }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException("Addition requires both left and right operands");
            }
            return new Addition(fragment, left, right);
        }
    }
}
