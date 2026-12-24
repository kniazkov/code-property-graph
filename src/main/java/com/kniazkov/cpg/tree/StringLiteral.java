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
import java.util.Objects;
import java.util.Set;

/** A string literal with optional decoded text and authoritative target code units when known. */
public final class StringLiteral extends Literal {
    public static final Property<String> STRING_VALUE = new Property<>("stringValue", String.class);
    public static final Property<Boolean> WIDE = Properties.WIDE;
    public static final Type TYPE = new StringLiteralType();
    private final String value;
    private final boolean wide;
    private final List<StringLiteralPart> parts;

    public StringLiteral(final Fragment fragment, final String value, final boolean wide) {
        this(fragment, Objects.requireNonNull(value, "value"), wide, List.of(), null, null);
    }

    public StringLiteral(final Fragment fragment, final String value, final boolean wide,
                         final List<StringLiteralPart> parts) {
        this(fragment, Objects.requireNonNull(value, "value"), wide, parts, null, null);
    }

    /** A single written or generated token retains its spelling independently of its decoded value. */
    public static StringLiteral token(final Fragment fragment, final String value, final boolean wide, final String spelling) {
        return new StringLiteral(fragment, Objects.requireNonNull(value, "value"), wide, List.of(), spelling, null);
    }

    /** A raw-only token has no honest Unicode projection; it still retains its exact written spelling. */
    public static StringLiteral rawToken(final Fragment fragment, final boolean wide, final String spelling,
                                         final List<BigInteger> codes) {
        if (spelling == null || spelling.isEmpty()) throw new IllegalArgumentException("Raw string requires token spelling");
        return new StringLiteral(fragment, null, wide, List.of(), spelling, codes);
    }

    /** A concatenated raw-only literal owns its constituent tokens, even if the aggregate codes are unknown. */
    public static StringLiteral rawSequence(final Fragment fragment, final boolean wide, final List<StringLiteralPart> parts,
                                            final List<BigInteger> codes) {
        if (parts.isEmpty() || parts.stream().allMatch(part -> part.decodedValue().isPresent())) {
            throw new IllegalArgumentException("Raw string sequence requires at least one raw-only token");
        }
        return new StringLiteral(fragment, null, wide, parts, null, codes);
    }

    private StringLiteral(final Fragment fragment, final String value, final boolean wide,
                          final List<StringLiteralPart> parts, final String spelling, final List<BigInteger> codes) {
        super(fragment, ownProperties(value, wide, spelling, codes));
        this.parts = List.copyOf(parts);
        if (value != null && this.parts.stream().anyMatch(part -> part.decodedValue().isEmpty())
            || codes != null && !consistentParts(this.parts, codes)) {
            throw new IllegalArgumentException("String literal contradicts its constituent tokens");
        }
        this.value = value;
        this.wide = wide;
    }

    private static Map<Property<?>, Object> ownProperties(final String value, final boolean wide,
                                                         final String spelling, final List<BigInteger> codes) {
        final Map<Property<?>, Object> values = new HashMap<>();
        if (value == null) {
            values.put(Properties.STRING_TEXT_UNAVAILABLE, true);
        } else {
            values.put(STRING_VALUE, value);
        }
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
        final long minimum = value == null ? 1 : (long) value.codePointCount(0, value.length()) + 1;
        return codes.size() >= minimum && (value == null || !wide || codes.size() == minimum)
            && codes.getLast().signum() == 0 && codes.stream().noneMatch(code -> code.signum() < 0)
            && (value != null || StringPartCodes.hasNonScalar(codes));
    }

    private static boolean consistentParts(final List<StringLiteralPart> parts, final List<BigInteger> codes) {
        // Legacy graphs have no part-level unit sequences; retain their established aggregate.
        if (parts.stream().allMatch(part -> part.executionCodes().isEmpty())) return true;
        int position = 0;
        for (final StringLiteralPart part : parts) {
            final var units = part.executionCodes().orElse(null);
            if (units == null || units.size() > codes.size() - 1 - position) return false;
            for (final BigInteger unit : units) {
                if (!unit.equals(codes.get(position++))) return false;
            }
        }
        return position == codes.size() - 1;
    }

    /** Adds the exact target code-unit sequence, including one final zero after concatenation. */
    public StringLiteral withExecutionCodes(final List<BigInteger> codes) {
        return new StringLiteral(fragment().orElse(null), value, wide, parts, spelling().orElse(null), List.copyOf(codes));
    }

    /** Historical or unmapped strings do not contain invented execution-code evidence. */
    public Optional<List<BigInteger>> executionCodes() {
        return property(Properties.STRING_CODES).map(CharacterCodes::values);
    }

    public Optional<String> decodedValue() { return Optional.ofNullable(value); }

    /** Legacy accessor for a lossless decoded projection, not a replacement string for raw-only units. */
    public String value() {
        return decodedValue().orElseThrow(() -> new IllegalStateException("String literal has no decoded Unicode projection"));
    }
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
        @Override public Set<Property<?>> properties() { return Set.of(STRING_VALUE, WIDE, Properties.RAW_SPELLING, Properties.STRING_CODES, Properties.STRING_TEXT_UNAVAILABLE); }
        @Override public Set<AbstractType> parents() { return Set.of(ExpressionType.INSTANCE); }
        @Override public Builder builder() { return new StringLiteralBuilder(); }
    }

    public static final class StringLiteralBuilder implements Builder {
        private Fragment fragment;
        private String value;
        private Boolean wide;
        private boolean projectionUnavailable;
        private String spelling;
        private List<BigInteger> codes;
        private List<StringLiteralPart> parts = List.of();

        @Override public void setFragment(final Fragment fragment) { this.fragment = fragment; }
        @Override public <T> boolean setProperty(final Property<T> key, final T item) {
            if (STRING_VALUE.equals(key) && item instanceof String text) {
                value = text;
                return true;
            }
            if (Properties.STRING_TEXT_UNAVAILABLE.equals(key) && item instanceof Boolean unavailable && unavailable) {
                projectionUnavailable = true;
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
        @Override public boolean valid() {
            final boolean validProjection = projectionUnavailable
                ? value == null && (spelling != null && !spelling.isEmpty() || parts.stream().anyMatch(part -> part.decodedValue().isEmpty()))
                : value != null && parts.stream().allMatch(part -> part.decodedValue().isPresent());
            return validProjection && wide != null && (spelling == null || parts.isEmpty())
                && (codes == null || validCodes(value, wide, codes) && consistentParts(parts, codes));
        }
        @Override public Node create() {
            if (!valid()) {
                throw new IllegalStateException("StringLiteral requires a consistent text projection, width and code units");
            }
            return new StringLiteral(fragment, value, wide, parts, spelling, codes);
        }
    }
}
