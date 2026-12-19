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

/** A constituent token of a concatenated string, not an independently evaluated expression. */
public record StringLiteralPart(Fragment range, String value, boolean wide, String spelling) implements Node {
    public static final Property<String> SPELLING = new Property<>("stringSpelling", String.class);
    public static final Type TYPE = new PartType();

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.of(range); }
    @Override public List<Node> children(final String tag) { return List.of(); }
    @Override public Map<Property<?>, Object> properties() {
        return Map.of(StringLiteral.STRING_VALUE, value, StringLiteral.WIDE, wide, SPELLING, spelling);
    }

    private static final class PartType implements Type {
        @Override public String name() { return "stringLiteralPart"; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() { return Set.of(StringLiteral.STRING_VALUE, StringLiteral.WIDE, SPELLING); }
        @Override public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
        @Override public Builder builder() { return new PartBuilder(); }
    }

    private static final class PartBuilder implements Builder {
        private Fragment range;
        private String value;
        private Boolean wide;
        private String spelling;

        @Override public void setFragment(final Fragment fragment) { range = fragment; }
        @Override public <T> boolean setProperty(final Property<T> key, final T item) {
            if (StringLiteral.STRING_VALUE.equals(key) && item instanceof String text) {
                value = text;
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
        @Override public boolean valid() { return range != null && value != null && wide != null && spelling != null; }
        @Override public Node create() {
            if (!valid()) {
                throw new IllegalStateException("StringLiteralPart requires range, value, spelling and width");
            }
            return new StringLiteralPart(range, value, wide, spelling);
        }
    }
}
