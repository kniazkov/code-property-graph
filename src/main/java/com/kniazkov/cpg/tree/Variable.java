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
import java.util.Set;

/**
 * An expression that uses a variable.
 */
public final class Variable implements Expression {

    /**
     * The type of a variable usage.
     */
    public static final Type TYPE = new VariableType();

    private static final String NAME = "name";

    private final Fragment fragment;
    private final String name;

    /**
     * Creates a variable usage.
     *
     * @param fragment the source fragment
     * @param name     the variable name
     */
    public Variable(final Fragment fragment, final String name) {
        this.fragment = Objects.requireNonNull(fragment, "fragment");
        this.name = Objects.requireNonNull(name, "name");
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
    public Fragment fragment() {
        return fragment;
    }

    @Override
    public Map<String, String> properties() {
        return Map.of(NAME, name);
    }

    @Override
    public List<Node> children(final String tag) {
        return List.of();
    }

    /**
     * The type descriptor of a variable usage.
     */
    private static final class VariableType implements Type {

        @Override
        public String name() {
            return "variable";
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Collections.emptySet();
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

        private Fragment fragment = Fragment.EMPTY;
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
        public boolean setProperty(final String key, final String value) {
            if (!NAME.equals(key) || value == null) {
                return false;
            }
            this.name = value;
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
