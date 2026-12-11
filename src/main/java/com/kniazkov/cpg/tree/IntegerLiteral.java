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
 * An integer literal expression.
 */
public final class IntegerLiteral extends Literal {

    /**
     * The type of an integer literal.
     */
    public static final Type TYPE = new IntegerLiteralType();

    private static final String VALUE = "value";

    private final int value;

    /**
     * Creates an integer literal.
     *
     * @param fragment the source fragment, or {@code null} if absent
     * @param value    the integer value
     */
    public IntegerLiteral(final Fragment fragment, final int value) {
        super(fragment, Map.of(VALUE, Integer.toString(value)));
        this.value = value;
    }

    /**
     * Returns the integer value.
     *
     * @return the integer value
     */
    public int value() {
        return value;
    }

    @Override
    public Type type() {
        return TYPE;
    }

    /**
     * The type descriptor of an integer literal.
     */
    private static final class IntegerLiteralType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = Collections.emptySet();
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);

        @Override
        public String name() {
            return "integer";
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
            return new IntegerLiteralBuilder();
        }
    }

    /**
     * Builds an integer literal.
     */
    public static final class IntegerLiteralBuilder implements Builder {

        private Fragment fragment;
        private Integer value;

        /**
         * Sets the integer value.
         *
         * @param value the integer value
         * @return this builder
         */
        public IntegerLiteralBuilder setValue(final int value) {
            this.value = value;
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public boolean setProperty(final String name, final String text) {
            if (!VALUE.equals(name)) {
                return false;
            }
            try {
                value = Integer.valueOf(text);
                return true;
            } catch (final NumberFormatException exception) {
                return false;
            }
        }

        @Override
        public boolean setChildren(final String tag, final List<Node> nodes) {
            return false;
        }

        @Override
        public boolean valid() {
            return value != null;
        }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException("IntegerLiteral requires a value");
            }
            return new IntegerLiteral(fragment, value);
        }
    }
}
