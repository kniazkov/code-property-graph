/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Exact written decimal value and requested precision before target rounding. */
public final class FloatingLiteral extends Literal {
    public static final Type TYPE = new Descriptor();

    /** The language type required by the written suffix, not a computed semantic type edge. */
    public enum Precision { FLOAT, DOUBLE, LONG_DOUBLE }

    public FloatingLiteral(final Fragment fragment, final String spelling, final String mantissa,
                           final BigInteger exponent, final Precision precision) {
        super(fragment, Map.of(Properties.RAW_SPELLING, spelling, Properties.FLOATING_MANTISSA, mantissa,
            Properties.FLOATING_EXPONENT, exponent, Properties.FLOATING_PRECISION, precision.name()));
        if (!validMantissa(mantissa)) {
            throw new IllegalArgumentException("Floating literal requires decimal digits in its mantissa");
        }
    }

    private static boolean validMantissa(final String text) {
        if (text.isEmpty() || text.equals(".")) {
            return false;
        }
        boolean point = false;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '.' && !point) {
                point = true;
            } else if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    public String spelling() {
        return property(Properties.RAW_SPELLING).orElseThrow();
    }

    /** Preserves all mantissa digits, including leading and trailing zeros and a written point. */
    public String mantissa() {
        return property(Properties.FLOATING_MANTISSA).orElseThrow();
    }

    /** Written decimal exponent; zero if omitted. It need not fit any machine integer type. */
    public BigInteger exponent() {
        return property(Properties.FLOATING_EXPONENT).orElseThrow();
    }

    public Precision precision() {
        return Precision.valueOf(property(Properties.FLOATING_PRECISION).orElseThrow());
    }

    public BigInteger significand() {
        return new BigInteger(mantissa().replace(".", ""));
    }

    /** The exact value is significand * 10^decimalExponent; no power is materialized. */
    public BigInteger decimalExponent() {
        final String text = mantissa();
        final int point = text.indexOf('.');
        final int digits = point < 0 ? 0 : text.length() - point - 1;
        return exponent().subtract(BigInteger.valueOf(digits));
    }

    @Override public Type type() { return TYPE; }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.RAW_SPELLING, Properties.FLOATING_MANTISSA,
            Properties.FLOATING_EXPONENT, Properties.FLOATING_PRECISION);

        @Override public String name() { return Identifiers.FLOATING_LITERAL; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() { return PROPERTIES; }
        @Override public Builder builder() { return new LiteralBuilder(); }
    }

    private static final class LiteralBuilder implements Builder {
        private Fragment fragment;
        private String spelling;
        private String mantissa;
        private BigInteger exponent;
        private Precision precision;

        @Override public void setFragment(final Fragment range) { fragment = range; }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T item) {
            if (Properties.RAW_SPELLING.equals(key) && item instanceof String text) {
                spelling = text;
                return true;
            }
            if (Properties.FLOATING_MANTISSA.equals(key) && item instanceof String text && validMantissa(text)) {
                mantissa = text;
                return true;
            }
            if (Properties.FLOATING_EXPONENT.equals(key) && item instanceof BigInteger number) {
                exponent = number;
                return true;
            }
            if (Properties.FLOATING_PRECISION.equals(key) && item instanceof String kind) {
                try {
                    precision = Precision.valueOf(kind);
                    return true;
                } catch (final IllegalArgumentException invalid) {
                    return false;
                }
            }
            return false;
        }

        @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
        @Override public boolean valid() { return spelling != null && mantissa != null && exponent != null && precision != null; }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException("FloatingLiteral requires spelling, mantissa, exponent and precision");
            }
            return new FloatingLiteral(fragment, spelling, mantissa, exponent, precision);
        }
    }
}
