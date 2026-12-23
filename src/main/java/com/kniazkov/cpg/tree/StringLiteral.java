/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** A decoded string, independently of how a language spells it. */
public final class StringLiteral extends Literal {
    public static final Property<String> STRING_VALUE = new Property<>("stringValue", String.class);
    public static final Property<Boolean> WIDE = new Property<>("wide", Boolean.class);
    public static final Type TYPE = new StringLiteralType();
    private final String value;
    private final boolean wide;
    private final List<StringLiteralPart> parts;

    public StringLiteral(final Fragment fragment, final String value, final boolean wide) {
        this(fragment, value, wide, List.of(), null);
    }

    public StringLiteral(final Fragment fragment, final String value, final boolean wide,
                         final List<StringLiteralPart> parts) {
        this(fragment, value, wide, parts, null);
    }

    /** A single written or generated token retains its spelling independently of its decoded value. */
    public static StringLiteral token(final Fragment fragment, final String value, final boolean wide, final String spelling) {
        return new StringLiteral(fragment, value, wide, List.of(), spelling);
    }

    private StringLiteral(final Fragment fragment, final String value, final boolean wide,
                          final List<StringLiteralPart> parts, final String spelling) {
        super(fragment, spelling == null ? Map.of(STRING_VALUE, value, WIDE, wide)
            : Map.of(STRING_VALUE, value, WIDE, wide, Properties.RAW_SPELLING, spelling));
        this.parts = List.copyOf(parts);
        this.value = value;
        this.wide = wide;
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
        @Override public Set<Property<?>> properties() { return Set.of(STRING_VALUE, WIDE, Properties.RAW_SPELLING); }
        @Override public Set<AbstractType> parents() { return Set.of(ExpressionType.INSTANCE); }
        @Override public Builder builder() { return new StringLiteralBuilder(); }
    }

    public static final class StringLiteralBuilder implements Builder {
        private Fragment fragment;
        private String value;
        private Boolean wide;
        private String spelling;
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
            return false;
        }
        @Override public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!"part".equals(tag) || !nodes.stream().allMatch(StringLiteralPart.class::isInstance)) {
                return false;
            }
            parts = nodes.stream().map(StringLiteralPart.class::cast).toList();
            return true;
        }
        @Override public boolean valid() { return value != null && wide != null && (spelling == null || parts.isEmpty()); }
        @Override public Node create() {
            if (!valid()) {
                throw new IllegalStateException("StringLiteral requires a value and a width");
            }
            return new StringLiteral(fragment, value, wide, parts, spelling);
        }
    }
}
