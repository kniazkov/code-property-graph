/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** The written ellipsis token, separate from ordinary parameters. */
public record Ellipsis(Fragment range, boolean precededByComma) implements Node {
    public static final Type TYPE = new Descriptor();
    private static final Map<Property<?>, Object> COMMA_PROPERTIES = Map.of(Properties.PRECEDED_BY_COMMA, true);

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(range); }
    @Override public Map<Property<?>, Object> properties() { return precededByComma ? COMMA_PROPERTIES : Map.of(); }
    @Override public List<Node> children(final String tag) { return List.of(); }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.PRECEDED_BY_COMMA);
        @Override public String name() { return Identifiers.ELLIPSIS; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() { return PROPERTIES; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private boolean precededByComma;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { if (!Properties.PRECEDED_BY_COMMA.equals(key) || !(value instanceof Boolean comma)) return false;
                    precededByComma = comma;
                    return true; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
                @Override public boolean valid() { return true; }
                @Override public Node create() { return new Ellipsis(fragment, precededByComma); }
            };
        }
    }
}
