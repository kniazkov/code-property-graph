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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A constituent token of a concatenated string, not an independently evaluated expression. */
public record StringLiteralPart(Fragment range, String value, boolean wide, String spelling,
                                Optional<StringPartCodes> codeEvidence) implements Node {
    public static final Property<String> SPELLING = new Property<>("stringSpelling", String.class);
    public static final Type TYPE = new PartType();

    /** Historical constructor; legacy parts may have no target-level code evidence. */
    public StringLiteralPart(final Fragment range, final String value, final boolean wide, final String spelling) {
        this(range, Objects.requireNonNull(value, "value"), wide, spelling, Optional.empty());
    }

    public StringLiteralPart(final Fragment range, final String value, final boolean wide, final String spelling,
                             final StringPartCodes codes) {
        this(range, value, wide, spelling, Optional.ofNullable(codes));
    }

    public StringLiteralPart {
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(codeEvidence, "codeEvidence");
        Objects.requireNonNull(spelling, "spelling");
        if (value == null && spelling.isEmpty() || codeEvidence.isPresent() && !validCodes(value, wide, codeEvidence.orElseThrow())) {
            throw new IllegalArgumentException("Invalid string literal part");
        }
    }

    public Optional<String> decodedValue() { return Optional.ofNullable(value); }

    /** Retains the existing text accessor for every representable string token. */
    @Override public String value() {
        return decodedValue().orElseThrow(() -> new IllegalStateException("String part has no decoded Unicode projection"));
    }

    /** The token sequence excludes a terminator, even when it ends with a written numeric zero. */
    public Optional<List<BigInteger>> executionCodes() {
        return codeEvidence.map(StringPartCodes::values);
    }

    private static boolean validCodes(final String value, final boolean wide, final StringPartCodes codes) {
        if (value == null) return StringPartCodes.hasNonScalar(codes.values());
        final int minimum = value.codePointCount(0, value.length());
        return codes.values().size() >= minimum && (!wide || codes.values().size() == minimum);
    }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.of(range); }
    @Override public List<Node> children(final String tag) { return List.of(); }
    @Override public Map<Property<?>, Object> properties() {
        final Map<Property<?>, Object> values = new HashMap<>();
        if (value == null) values.put(Properties.STRING_TEXT_UNAVAILABLE, true);
        else values.put(StringLiteral.STRING_VALUE, value);
        values.put(StringLiteral.WIDE, wide);
        values.put(SPELLING, spelling);
        codeEvidence.ifPresent(codes -> values.put(Properties.STRING_PART_CODES, codes));
        return Map.copyOf(values);
    }

    private static final class PartType implements Type {
        @Override public String name() { return "stringLiteralPart"; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() {
            return Set.of(StringLiteral.STRING_VALUE, StringLiteral.WIDE, SPELLING,
                Properties.STRING_TEXT_UNAVAILABLE, Properties.STRING_PART_CODES);
        }
        @Override public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
        @Override public Builder builder() { return new PartBuilder(); }
    }

    private static final class PartBuilder implements Builder {
        private Fragment range;
        private String value;
        private Boolean wide;
        private String spelling;
        private boolean projectionUnavailable;
        private StringPartCodes codes;

        @Override public void setFragment(final Fragment fragment) { range = fragment; }
        @Override public <T> boolean setProperty(final Property<T> key, final T item) {
            if (StringLiteral.STRING_VALUE.equals(key) && item instanceof String text) {
                value = text;
                return true;
            }
            if (Properties.STRING_TEXT_UNAVAILABLE.equals(key) && item instanceof Boolean unavailable && unavailable) {
                projectionUnavailable = true;
                return true;
            }
            if (Properties.STRING_PART_CODES.equals(key) && item instanceof StringPartCodes units) {
                codes = units;
                return true;
            }
            if (StringLiteral.WIDE.equals(key) && item instanceof Boolean variant) {
                wide = variant;
                return true;
            }
            if (SPELLING.equals(key) && item instanceof String text) {
                spelling = text;
                return true;
            }
            return false;
        }
        @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
        @Override public boolean valid() {
            return range != null && wide != null && spelling != null
                && (projectionUnavailable ? value == null && !spelling.isEmpty() : value != null)
                && (codes == null || validCodes(value, wide, codes));
        }
        @Override public Node create() {
            if (!valid()) {
                throw new IllegalStateException("StringLiteralPart requires range, consistent projection, spelling and width");
            }
            return new StringLiteralPart(range, value, wide, spelling, codes);
        }
    }
}
