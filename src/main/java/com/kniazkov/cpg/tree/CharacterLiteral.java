/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** A character literal with decoded text and an exact execution value. */
public final class CharacterLiteral extends Literal {
    public static final Type TYPE = new Descriptor();

    public CharacterLiteral(final Fragment fragment, final String decoded, final boolean wide,
                            final String spelling, final BigInteger value) {
        this(fragment, decoded, wide, spelling, value, null);
    }

    public CharacterLiteral(final Fragment fragment, final String decoded, final boolean wide,
                            final String spelling, final BigInteger value, final List<BigInteger> codes) {
        super(fragment, ownProperties(decoded, wide, spelling, value, codes));
        if (decoded.isEmpty()) {
            throw new IllegalArgumentException("Character literal must contain a character");
        }
    }

    private static Map<Property<?>, Object> ownProperties(final String decoded, final boolean wide,
        final String spelling, final BigInteger value, final List<BigInteger> codes) {
        if (codes == null) {
            // Historical nodes predate the selected execution-code property.
            return Map.of(Properties.CHARACTER_TEXT, decoded, Properties.WIDE, wide,
                Properties.RAW_SPELLING, spelling, Properties.CHARACTER_VALUE, value);
        }
        if (codes.size() != decoded.codePointCount(0, decoded.length()) || codes.stream().anyMatch(code -> code.signum() < 0)) {
            throw new IllegalArgumentException("Character execution code count or sign is invalid");
        }
        return Map.of(Properties.CHARACTER_TEXT, decoded, Properties.WIDE, wide,
            Properties.RAW_SPELLING, spelling, Properties.CHARACTER_VALUE, value,
            Properties.CHARACTER_CODES, new CharacterCodes(codes));
    }

    /** Ordered execution codes; historical nodes may not have this evidence. */
    public Optional<List<BigInteger>> executionCodes() {
        return property(Properties.CHARACTER_CODES).map(CharacterCodes::values);
    }

    /** Decoded source characters, before interpreting the target representation. */
    public String decoded() {
        return property(Properties.CHARACTER_TEXT).orElseThrow();
    }

    public int characterCount() {
        final String text = decoded();
        return text.codePointCount(0, text.length());
    }

    public boolean wide() {
        return property(Properties.WIDE).orElseThrow();
    }

    public String spelling() {
        return property(Properties.RAW_SPELLING).orElseThrow();
    }

    /** Exact signed or unsigned execution value, including zero and target-wide values. */
    public BigInteger exactValue() {
        return property(Properties.CHARACTER_VALUE).orElseThrow();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES =
            Set.of(Properties.CHARACTER_TEXT, Properties.WIDE, Properties.RAW_SPELLING, Properties.CHARACTER_VALUE, Properties.CHARACTER_CODES);

        @Override public String name() { return Identifiers.CHARACTER_LITERAL; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() { return PROPERTIES; }
        @Override public Builder builder() { return new LiteralBuilder(); }
    }

    private static final class LiteralBuilder implements Builder {
        private Fragment fragment;
        private String decoded;
        private Boolean wide;
        private String spelling;
        private BigInteger value;
        private List<BigInteger> codes;

        @Override public void setFragment(final Fragment range) { fragment = range; }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T item) {
            if (Properties.CHARACTER_TEXT.equals(key) && item instanceof String text) {
                decoded = text;
                return true;
            }
            if (Properties.WIDE.equals(key) && item instanceof Boolean variant) {
                wide = variant;
                return true;
            }
            if (Properties.RAW_SPELLING.equals(key) && item instanceof String text) {
                spelling = text;
                return true;
            }
            if (Properties.CHARACTER_VALUE.equals(key) && item instanceof BigInteger number) {
                value = number;
                return true;
            }
            if (Properties.CHARACTER_CODES.equals(key) && item instanceof CharacterCodes selected) {
                codes = selected.values();
                return true;
            }
            return false;
        }

        @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
        @Override public boolean valid() { return decoded != null && !decoded.isEmpty() && wide != null && spelling != null && value != null
            && (codes == null || codes.size() == decoded.codePointCount(0, decoded.length())); }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException("CharacterLiteral requires decoded text, width, spelling and value");
            }
            return new CharacterLiteral(fragment, decoded, wide, spelling, value, codes);
        }
    }
}
