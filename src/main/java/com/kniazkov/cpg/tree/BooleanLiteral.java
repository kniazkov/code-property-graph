/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** A Boolean literal, distinct from any integer literal. */
public final class BooleanLiteral extends Literal {
    public static final Type TYPE = new Descriptor();

    public BooleanLiteral(final Fragment fragment, final boolean value) {
        super(fragment, Map.of(Properties.BOOLEAN_VALUE, value));
    }

    public boolean value() {
        return property(Properties.BOOLEAN_VALUE).orElseThrow();
    }

    /** The ordinary language token spelling. Its physical origin is the fragment. */
    public String spelling() {
        return Boolean.toString(value());
    }

    @Override
    public Type type() {
        return TYPE;
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.BOOLEAN_VALUE);

        @Override public String name() { return Identifiers.BOOLEAN_LITERAL; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() { return PROPERTIES; }
        @Override public Builder builder() { return new LiteralBuilder(); }
    }

    private static final class LiteralBuilder implements Builder {
        private Fragment fragment;
        private Boolean value;

        @Override public void setFragment(final Fragment range) { fragment = range; }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T item) {
            if (Properties.BOOLEAN_VALUE.equals(key) && item instanceof Boolean flag) {
                value = flag;
                return true;
            }
            return false;
        }

        @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }

        // A boxed value distinguishes missing data from the legitimate value false.
        @Override public boolean valid() { return value != null; }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException("BooleanLiteral requires a value");
            }
            return new BooleanLiteral(fragment, value);
        }
    }
}
