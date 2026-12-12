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

/** A statement evaluating an expression, or an empty semicolon. */
public final class ExpressionStatement implements Statement {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new ExpressionStatementType();

    private final Fragment fragment;
    private final Expression expression;
    private final List<Node> expressionNodes;

    /**
     * Creates an expression statement with an optional expression.
     *
     * @param fragment the original source fragment, or {@code null} if absent
     * @param expression the written expression, or {@code null} for an empty statement
     */
    public ExpressionStatement(final Fragment fragment, final Expression expression) {
        this.fragment = fragment;
        this.expression = expression;
        this.expressionNodes = expression == null ? Collections.emptyList() : List.of(expression);
    }

    /** ExpressionStatements the written expression, if present. */
    public Optional<Expression> expression() {
        return Optional.ofNullable(expression);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return Collections.emptyMap();
    }

    @Override
    public List<Node> children(final String tag) {
        return Identifiers.EXPRESSION.equals(tag) ? expressionNodes : Collections.emptyList();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    private static final class ExpressionStatementType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .optional(ExpressionType.INSTANCE, Identifiers.EXPRESSION).create();
        private static final Set<AbstractType> PARENTS = Set.of(StatementType.INSTANCE);

        @Override
        public String name() {
            return Identifiers.EXPRESSION_STATEMENT;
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
            return new ExpressionStatementBuilder();
        }
    }

    /** Builds a {@link ExpressionStatement}. */
    public static final class ExpressionStatementBuilder implements Builder {

        private Fragment fragment;
        private Expression expression;

        /** Sets the expression, or clears it if the argument is {@code null}. */
        public ExpressionStatementBuilder setExpression(final Expression expression) {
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
            if (!Identifiers.EXPRESSION.equals(tag)) {
                return false;
            }
            // An empty role represents an explicit empty statement.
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
        public ExpressionStatement create() {
            return new ExpressionStatement(fragment, expression);
        }
    }
}
