/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.math.BigInteger;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * An integer literal expression.
 */
public final class IntegerLiteral extends Literal {

    /** Written token spelling when the canonical numeric value does not encode it. */
    public static final Property<String> SPELLING = new Property<>("integerSpelling", String.class);

    /**
     * The type of an integer literal.
     */
    public static final Type TYPE = new IntegerLiteralType();

    private final BigInteger value;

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
        // Keep the old synthetic signed-int constructor and old JSON documents readable.
        this(fragment, spelling, BigInteger.valueOf(value));
    }

    /** Creates a literal with a nonnegative magnitude of arbitrary precision. */
    public IntegerLiteral(final Fragment fragment, final BigInteger value) {
        this(fragment, value, null);
    }

    /** Creates an exact magnitude with the optional written token spelling. */
    public IntegerLiteral(final Fragment fragment, final BigInteger value, final String spelling) {
        this(fragment, spelling, requireMagnitude(value));
    }

    private IntegerLiteral(final Fragment fragment, final String spelling, final BigInteger value) {
        super(fragment, ownProperties(value, spelling));
        this.value = value;
    }

    private static BigInteger requireMagnitude(final BigInteger value) {
        Objects.requireNonNull(value, "value");
        if (value.signum() < 0) {
            throw new IllegalArgumentException("Integer literal magnitude must be nonnegative");
        }
        return value;
    }

    private static Map<Property<?>, Object> ownProperties(final BigInteger value, final String spelling) {
        // The small wire format and typed property remain exactly as before; there is no
        // truncated projection alongside the wide representation.
        if (value.bitLength() <= 31) {
            return spelling == null ? Map.of(Properties.VALUE, value.intValueExact())
                : Map.of(Properties.VALUE, value.intValueExact(), SPELLING, spelling);
        }
        return spelling == null ? Map.of(Properties.EXACT_INTEGER_VALUE, value)
            : Map.of(Properties.EXACT_INTEGER_VALUE, value, SPELLING, spelling);
    }

    /**
     * Returns the historical signed int value.
     *
     * @throws ArithmeticException if the exact magnitude cannot be represented as an int
     */
    public int value() {
        return value.intValueExact();
    }

    /** Returns the exact value, including historical signed synthetic int literals. */
    public BigInteger exactValue() {
        return value;
    }

    /** Returns the written spelling or the canonical decimal representation of a legacy node. */
    public String spelling() {
        return property(SPELLING).orElseGet(value::toString);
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
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.VALUE, Properties.EXACT_INTEGER_VALUE, SPELLING);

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
        private BigInteger value;
        private boolean exactEncoding;
        private String spelling;

        /**
         * Sets the integer value.
         *
         * @param value the integer value
         * @return this builder
         */
        public IntegerLiteralBuilder setValue(final int value) {
            this.value = BigInteger.valueOf(value);
            exactEncoding = false;
            return this;
        }

        /** Sets an exact nonnegative magnitude, replacing the previous builder value. */
        public IntegerLiteralBuilder setValue(final BigInteger value) {
            this.value = requireMagnitude(value);
            exactEncoding = true;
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
            // Property ingestion (including JSON) requires one unambiguous value encoding.
            if (Properties.VALUE.equals(key) && value instanceof Integer small) {
                if (this.value != null && exactEncoding) {
                    return false;
                }
                setValue(small);
                return true;
            }
            if (Properties.EXACT_INTEGER_VALUE.equals(key) && value instanceof BigInteger exact
                && exact.signum() >= 0) {
                if (this.value != null && !exactEncoding) {
                    return false;
                }
                setValue(exact);
                return true;
            }
            return false;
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
            return new IntegerLiteral(fragment, spelling, value);
        }
    }
}
