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

/**
 * An invocation placeholder before function-like substitution is implemented.
 */
public final class PendingMacroExpression implements Expression {

    /**
     * The type of a pending macro expression.
     */
    public static final Type TYPE = new PendingMacroExpressionType();

    private final Fragment fragment;
    private final String name;
    private final Map<Property<?>, Object> properties;

    /**
     * Creates a pending macro expression.
     *
     * @param fragment the source fragment, or {@code null} if absent
     * @param name     the macro name
     */
    public PendingMacroExpression(final Fragment fragment, final String name) {
        this.fragment = fragment;
        this.name = Objects.requireNonNull(name, "name");
        this.properties = Map.of(Properties.NAME, name);
    }

    /**
     * Returns the macro name.
     *
     * @return the macro name
     */
    public String name() {
        return name;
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
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return Collections.emptyList();
    }

    /**
     * The type descriptor of a pending macro expression.
     */
    private static final class PendingMacroExpressionType implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.NAME);

        @Override
        public String name() {
            return "cpp.pendingMacroExpression";
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Collections.emptySet();
        }

        @Override
        public Set<Property<?>> properties() {
            return PROPERTIES;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new PendingMacroExpressionBuilder();
        }
    }

    /**
     * Builds a pending macro expression.
     */
    public static final class PendingMacroExpressionBuilder implements Builder {

        private Fragment fragment;
        private String name;

        /**
         * Sets the macro name.
         *
         * @param name the macro name
         * @return this builder
         */
        public PendingMacroExpressionBuilder setName(final String name) {
            this.name = Objects.requireNonNull(name, "name");
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            if (!Properties.NAME.equals(key) || !Properties.NAME.valueType().isInstance(value)) {
                return false;
            }
            this.name = Properties.NAME.valueType().cast(value);
            return true;
        }

        @Override
        public boolean setChildren(final String tag, final List<Node> nodes) {
            return false;
        }

        @Override
        public boolean valid() {
            return name != null;
        }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException("PendingMacroExpression requires a name");
            }
            return new PendingMacroExpression(fragment, name);
        }
    }
}
