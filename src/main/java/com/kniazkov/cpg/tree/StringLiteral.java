/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** A decoded string, independently of how a language spells it. */
public final class StringLiteral extends Literal {
    public static final Property<String> STRING_VALUE = new Property<>("stringValue", String.class);
    public static final Property<Boolean> WIDE = Properties.WIDE;
    public static final Type TYPE = new StringLiteralType();
    private final String value;
    private final boolean wide;
    private final List<StringLiteralPart> parts;

    public StringLiteral(final Fragment fragment, final String value, final boolean wide) {
        this(fragment, value, wide, List.of(), null, null);
    }

    public StringLiteral(final Fragment fragment, final String value, final boolean wide,
                         final List<StringLiteralPart> parts) {
        this(fragment, value, wide, parts, null, null);
    }

    /** A single written or generated token retains its spelling independently of its decoded value. */
    public static StringLiteral token(final Fragment fragment, final String value, final boolean wide, final String spelling) {
        return new StringLiteral(fragment, value, wide, List.of(), spelling, null);
    }

    private StringLiteral(final Fragment fragment, final String value, final boolean wide,
                          final List<StringLiteralPart> parts, final String spelling, final List<BigInteger> codes) {
        super(fragment, ownProperties(value, wide, spelling, codes));
        this.parts = List.copyOf(parts);
        this.value = value;
        this.wide = wide;
    }

    private static Map<Property<?>, Object> ownProperties(final String value, final boolean wide,
                                                         final String spelling, final List<BigInteger> codes) {
        final Map<Property<?>, Object> values = new HashMap<>();
        values.put(STRING_VALUE, value);
        values.put(WIDE, wide);
        if (spelling != null) {
            values.put(Properties.RAW_SPELLING, spelling);
        }
        if (codes != null) {
            if (!validCodes(value, wide, codes)) {
                throw new IllegalArgumentException("String execution codes must end in a terminator");
            }
            values.put(Properties.STRING_CODES, new CharacterCodes(codes));
        }
        return Map.copyOf(values);
    }

    private static boolean validCodes(final String value, final boolean wide, final List<BigInteger> codes) {
        final long minimum = (long) value.codePointCount(0, value.length()) + 1;
        return codes.size() >= minimum && (!wide || codes.size() == minimum)
            && codes.getLast().signum() == 0 && codes.stream().noneMatch(code -> code.signum() < 0);
    }

    /** Adds the exact target code-unit sequence, including one final zero after concatenation. */
    public StringLiteral withExecutionCodes(final List<BigInteger> codes) {
        return new StringLiteral(fragment().orElse(null), value, wide, parts, spelling().orElse(null), List.copyOf(codes));
    }

    /** Historical or unmapped strings do not contain invented execution-code evidence. */
    public Optional<List<BigInteger>> executionCodes() {
        return property(Properties.STRING_CODES).map(CharacterCodes::values);
    }

    public String value() { return value; }
    public boolean wide() { return wide; }
    public List<StringLiteralPart> parts() { return parts; }
    /** Single-token spelling, absent for older graphs and concatenated sequences. */
    public Optional<String> spelling() { return property(Properties.RAW_SPELLING); }
    @Override public List<Node> children(final String tag) {
        return "part".equals(tag) ? List.copyOf(parts) : List.of();
    }
    @Override public Type type() { return TYPE; }

    private static final class StringLiteralType implements Type {
        @Override public String name() { return "stringLiteral"; }
        @Override public Set<ChildDescriptor> children() {
            return ChildDescriptor.builder().list(StringLiteralPart.TYPE, "part").create();
        }
        @Override public Set<Property<?>> properties() { return Set.of(STRING_VALUE, WIDE, Properties.RAW_SPELLING, Properties.STRING_CODES); }
        @Override public Set<AbstractType> parents() { return Set.of(ExpressionType.INSTANCE); }
        @Override public Builder builder() { return new StringLiteralBuilder(); }
    }

    public static final class StringLiteralBuilder implements Builder {
        private Fragment fragment;
        private String value;
        private Boolean wide;
        private String spelling;
        private List<BigInteger> codes;
        private List<StringLiteralPart> parts = List.of();

        @Override public void setFragment(final Fragment fragment) { this.fragment = fragment; }
        @Override public <T> boolean setProperty(final Property<T> key, final T item) {
            if (STRING_VALUE.equals(key) && item instanceof String text) {
                value = text;
                return true;
            }
            if (WIDE.equals(key) && item instanceof Boolean variant) {
                wide = variant;
                return true;
            }
            if (Properties.RAW_SPELLING.equals(key) && item instanceof String text) {
                spelling = text;
                return true;
            }
            if (Properties.STRING_CODES.equals(key) && item instanceof CharacterCodes selected) {
                codes = selected.values();
                return true;
            }
            return false;
        }
        @Override public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!"part".equals(tag) || !nodes.stream().allMatch(StringLiteralPart.class::isInstance)) {
                return false;
            }
            parts = nodes.stream().map(StringLiteralPart.class::cast).toList();
            return true;
        }
        @Override public boolean valid() { return value != null && wide != null && (spelling == null || parts.isEmpty())
            && (codes == null || validCodes(value, wide, codes)); }
        @Override public Node create() {
            if (!valid()) {
                throw new IllegalStateException("StringLiteral requires a value and a width");
            }
            return new StringLiteral(fragment, value, wide, parts, spelling, codes);
        }
    }
}
