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

/** A character literal with optional decoded text and an exact execution value. */
public final class CharacterLiteral extends Literal {
    public static final Type TYPE = new Descriptor();

    public CharacterLiteral(final Fragment fragment, final String decoded, final boolean wide,
                            final String spelling, final BigInteger value) {
        this(fragment, decoded, wide, spelling, value, null);
    }

    public CharacterLiteral(final Fragment fragment, final String decoded, final boolean wide,
                            final String spelling, final BigInteger value, final List<BigInteger> codes) {
        super(fragment, ownProperties(Objects.requireNonNull(decoded, "decoded"), wide, spelling, value, codes));
    }

    /** A fitting numeric code unit may have no lossless decoded Unicode character. */
    public static CharacterLiteral raw(final Fragment fragment, final boolean wide, final String spelling,
                                       final BigInteger value, final List<BigInteger> codes) {
        return new CharacterLiteral(fragment, wide, spelling, value, codes);
    }

    private CharacterLiteral(final Fragment fragment, final boolean wide, final String spelling,
                             final BigInteger value, final List<BigInteger> codes) {
        super(fragment, ownProperties(null, wide, spelling, value, codes));
    }

    private static boolean validCodes(final String decoded, final List<BigInteger> codes) {
        if (decoded == null) {
            return codes != null && CharacterCodes.hasNonScalar(codes);
        }
        return !decoded.isEmpty() && (codes == null || codes.size() == decoded.codePointCount(0, decoded.length()));
    }

    private static Map<Property<?>, Object> ownProperties(final String decoded, final boolean wide,
        final String spelling, final BigInteger value, final List<BigInteger> codes) {
        if (!validCodes(decoded, codes) || decoded == null && (spelling == null || spelling.isEmpty())) {
            throw new IllegalArgumentException("Invalid character projection or code units");
        }
        final Map<Property<?>, Object> properties = new HashMap<>();
        if (decoded == null) {
            properties.put(Properties.CHARACTER_TEXT_UNAVAILABLE, true);
        } else {
            properties.put(Properties.CHARACTER_TEXT, decoded);
        }
        properties.put(Properties.WIDE, wide);
        properties.put(Properties.RAW_SPELLING, spelling);
        properties.put(Properties.CHARACTER_VALUE, value);
        if (codes != null) {
            properties.put(Properties.CHARACTER_CODES, new CharacterCodes(codes));
        }
        return Map.copyOf(properties);
    }

    /** Ordered execution codes; historical nodes may not have this evidence. */
    public Optional<List<BigInteger>> executionCodes() {
        return property(Properties.CHARACTER_CODES).map(CharacterCodes::values);
    }

    /** Lossless decoded source characters, when all numeric units have a Unicode projection. */
    public Optional<String> decodedValue() {
        return property(Properties.CHARACTER_TEXT);
    }

    /** Existing text accessor; raw-only literals deliberately have no replacement text. */
    public String decoded() {
        return decodedValue().orElseThrow(() -> new IllegalStateException("Character literal has no decoded Unicode projection"));
    }

    public int characterCount() {
        // One code unit per character or escape under the character-literal policy.
        // Older graphs without selected codes retain their decoded scalar count.
        return executionCodes().map(List::size).orElseGet(() -> {
            final String text = decoded();
            return text.codePointCount(0, text.length());
        });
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
            Set.of(Properties.CHARACTER_TEXT, Properties.WIDE, Properties.RAW_SPELLING, Properties.CHARACTER_VALUE,
                Properties.CHARACTER_CODES, Properties.CHARACTER_TEXT_UNAVAILABLE);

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
        private boolean projectionUnavailable;

        @Override public void setFragment(final Fragment range) { fragment = range; }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T item) {
            if (Properties.CHARACTER_TEXT.equals(key) && item instanceof String text) {
                decoded = text;
                return true;
            }
            if (Properties.CHARACTER_TEXT_UNAVAILABLE.equals(key) && item instanceof Boolean unavailable && unavailable) {
                projectionUnavailable = true;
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
        @Override public boolean valid() {
            return wide != null && spelling != null && value != null
                && (projectionUnavailable ? decoded == null && !spelling.isEmpty() : decoded != null)
                && validCodes(decoded, codes);
        }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException("CharacterLiteral requires consistent projection, width, spelling and value");
            }
            return projectionUnavailable ? CharacterLiteral.raw(fragment, wide, spelling, value, codes)
                : new CharacterLiteral(fragment, decoded, wide, spelling, value, codes);
        }
    }
}
