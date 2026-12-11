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
 * An expression that uses a variable.
 */
public final class Variable implements Expression {

    /**
     * The name property of the node.
     */
    public static final Property<String> NAME_PROPERTY = Declarator.NAME_PROPERTY;

    /**
     * The type of a variable usage.
     */
    public static final Type TYPE = new VariableType();
    private static final List<Node> NO_CHILDREN = Collections.emptyList();

    private final Fragment fragment;
    private final String name;
    private final Map<Property<?>, Object> properties;

    /**
     * Creates a variable usage.
     *
     * @param fragment the source fragment, or {@code null} if absent
     * @param name     the variable name
     */
    public Variable(final Fragment fragment, final String name) {
        this.fragment = fragment;
        this.name = Objects.requireNonNull(name, "name");
        this.properties = Map.of(NAME_PROPERTY, name);
    }

    /**
     * Returns the variable name.
     *
     * @return the variable name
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
        return NO_CHILDREN;
    }

    /**
     * The type descriptor of a variable usage.
     */
    private static final class VariableType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = Collections.emptySet();
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(NAME_PROPERTY);

        @Override
        public String name() {
            return "variable";
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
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
            return new VariableBuilder();
        }
    }

    /**
     * Builds a variable usage.
     */
    public static final class VariableBuilder implements Builder {

        private Fragment fragment;
        private String name;

        /**
         * Sets the variable name.
         *
         * @param name the variable name
         * @return this builder
         */
        public VariableBuilder setName(final String name) {
            this.name = Objects.requireNonNull(name, "name");
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            if (!NAME_PROPERTY.equals(key) || !NAME_PROPERTY.valueType().isInstance(value)) {
                return false;
            }
            this.name = NAME_PROPERTY.valueType().cast(value);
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
                throw new IllegalStateException("Variable requires a name");
            }
            return new Variable(fragment, name);
        }
    }
}
