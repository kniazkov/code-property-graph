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
import java.util.Set;

/** A return statement with an optional expression. */
public final class Return implements Statement {

    /** The role for the optional return expression. */
    public static final String EXPRESSION = "expression";

    /** The shared syntax type of this node. */
    public static final Type TYPE = new ReturnType();

    private final Fragment fragment;
    private final Expression expression;
    private final List<Node> expressionNodes;

    /**
     * Creates a return statement with an optional expression.
     *
     * @param fragment the original source fragment, or {@code null} if absent
     * @param expression the written expression, or {@code null} for a bare return
     */
    public Return(final Fragment fragment, final Expression expression) {
        this.fragment = fragment;
        this.expression = expression;
        this.expressionNodes = expression == null ? Collections.emptyList() : List.of(expression);
    }

    /** Returns the written expression, if present. */
    public Optional<Expression> expression() {
        return Optional.ofNullable(expression);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return Collections.emptyMap();
    }

    @Override
    public List<Node> children(final String tag) {
        return EXPRESSION.equals(tag) ? expressionNodes : Collections.emptyList();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    private static final class ReturnType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .optional(ExpressionType.INSTANCE, EXPRESSION).create();
        private static final Set<AbstractType> PARENTS = Set.of(StatementType.INSTANCE);

        @Override
        public String name() {
            return "return";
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
            return new ReturnBuilder();
        }
    }

    /** Builds a {@link Return}. */
    public static final class ReturnBuilder implements Builder {

        private Fragment fragment;
        private Expression expression;

        /** Sets the expression, or clears it if the argument is {@code null}. */
        public ReturnBuilder setExpression(final Expression expression) {
            this.expression = expression;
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
            if (!EXPRESSION.equals(tag)) {
                return false;
            }
            // An empty role is a bare return, not an invalid or missing child.
            if (nodes.isEmpty()) {
                setExpression(null);
            } else if (nodes.size() == 1 && nodes.getFirst() instanceof Expression value) {
                setExpression(value);
            } else {
                return false;
            }
            return true;
        }

        @Override
        public boolean valid() {
            return true;
        }

        @Override
        public Return create() {
            return new Return(fragment, expression);
        }
    }
}
