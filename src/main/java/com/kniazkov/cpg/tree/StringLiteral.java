/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** A decoded string, independently of how a language spells it. */
public final class StringLiteral extends Literal {
    public static final Property<String> STRING_VALUE = new Property<>("stringValue", String.class);
    public static final Property<Boolean> WIDE = new Property<>("wide", Boolean.class);
    public static final Type TYPE = new StringLiteralType();
    private final String value;
    private final boolean wide;

    public StringLiteral(final Fragment fragment, final String value, final boolean wide) {
        super(fragment, Map.of(STRING_VALUE, value, WIDE, wide));
        this.value = value;
        this.wide = wide;
    }

    public String value() { return value; }
    public boolean wide() { return wide; }
    @Override public Type type() { return TYPE; }

    private static final class StringLiteralType implements Type {
        @Override public String name() { return "stringLiteral"; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() { return Set.of(STRING_VALUE, WIDE); }
        @Override public Set<AbstractType> parents() { return Set.of(ExpressionType.INSTANCE); }
        @Override public Builder builder() { return new StringLiteralBuilder(); }
    }

    public static final class StringLiteralBuilder implements Builder {
        private Fragment fragment;
        private String value;
        private Boolean wide;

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
            return false;
        }
        @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
        @Override public boolean valid() { return value != null && wide != null; }
        @Override public Node create() {
            if (!valid()) {
                throw new IllegalStateException("StringLiteral requires a value and a width");
            }
            return new StringLiteral(fragment, value, wide);
        }
    }
}
