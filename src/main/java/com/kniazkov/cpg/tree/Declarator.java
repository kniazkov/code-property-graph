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
 * A declarator: a single declared variable inside a {@link Declaration}.
 */
public final class Declarator implements Node {

    /**
     * The type of a declarator.
     */
    public static final Type TYPE = new DeclaratorType();

    private static final String NAME = "name";
    private static final List<Node> NO_CHILDREN = Collections.emptyList();

    private final Optional<Fragment> fragment;
    private final String name;
    private final Map<String, String> properties;

    /**
     * Creates a declarator.
     *
     * @param fragment the optional source fragment
     * @param name     the variable name
     */
    public Declarator(final Optional<Fragment> fragment, final String name) {
        this.fragment = Objects.requireNonNull(fragment, "fragment");
        this.name = Objects.requireNonNull(name, "name");
        this.properties = Map.of(NAME, name);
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
        return fragment;
    }

    @Override
    public Map<String, String> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return NO_CHILDREN;
    }

    /**
     * The type descriptor of a declarator.
     */
    private static final class DeclaratorType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = Collections.emptySet();
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

        @Override
        public String name() {
            return "declarator";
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
            return new DeclaratorBuilder();
        }
    }

    /**
     * Builds a declarator.
     */
    public static final class DeclaratorBuilder implements Builder {

        private Optional<Fragment> fragment = Optional.empty();
        private String name;

        /**
         * Sets the variable name.
         *
         * @param name the variable name
         * @return this builder
         */
        public DeclaratorBuilder setName(final String name) {
            this.name = Objects.requireNonNull(name, "name");
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Optional.of(fragment);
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
                throw new IllegalStateException("Declarator requires a name");
            }
            return new Declarator(fragment, name);
        }
    }
}
