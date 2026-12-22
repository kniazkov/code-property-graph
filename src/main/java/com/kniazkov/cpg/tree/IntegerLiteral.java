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
 * An integer literal expression.
 */
public final class IntegerLiteral extends Literal {

    /** Written token spelling when it carries a suffix that the numeric value does not encode. */
    public static final Property<String> SPELLING = new Property<>("integerSpelling", String.class);

    /**
     * The type of an integer literal.
     */
    public static final Type TYPE = new IntegerLiteralType();

    private final int value;

    /**
     * Creates an integer literal.
     *
     * @param fragment the source fragment, or {@code null} if absent
     * @param value    the integer value
     */
    public IntegerLiteral(final Fragment fragment, final int value) {
        this(fragment, value, null);
    }

    /** Creates an integer literal with its exact token spelling, if available. */
    public IntegerLiteral(final Fragment fragment, final int value, final String spelling) {
        super(fragment, spelling == null ? Map.of(Properties.VALUE, value)
            : Map.of(Properties.VALUE, value, SPELLING, spelling));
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

        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.VALUE, SPELLING);

        @Override
        public String name() {
            return Identifiers.INTEGER;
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
            return new IntegerLiteralBuilder();
        }
    }

    /**
     * Builds an integer literal.
     */
    public static final class IntegerLiteralBuilder implements Builder {

        private Fragment fragment;
        private Integer value;
        private String spelling;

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
        public <T> boolean setProperty(final Property<T> key, final T value) {
            if (SPELLING.equals(key) && value instanceof String text) {
                spelling = text;
                return true;
            }
            if (!Properties.VALUE.equals(key) || !Properties.VALUE.valueType().isInstance(value)) {
                return false;
            }
            this.value = Properties.VALUE.valueType().cast(value);
            return true;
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
            return new IntegerLiteral(fragment, value, spelling);
        }
    }
}
