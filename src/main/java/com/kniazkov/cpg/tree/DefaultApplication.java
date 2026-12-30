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

/** A detached application of a written default at one argument position of one call. */
public final class DefaultApplication implements Node {
    public static final Type TYPE = new Descriptor();

    private final Fragment fragment;
    private final int position;
    private final Map<Property<?>, Object> properties;

    /** The optional range describes the original expression, not a fabricated argument token. */
    public DefaultApplication(final Fragment fragment, final int position) {
        if (position < 0) throw new IllegalArgumentException("Negative default application position");
        this.fragment = fragment;
        this.position = position;
        this.properties = Map.of(Properties.DEFAULT_APPLICATION_POSITION, position);
    }

    public int position() { return position; }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return properties; }
    @Override public List<Node> children(final String tag) { return List.of(); }

    private static final class Descriptor implements Type {
        @Override public String name() { return Identifiers.DEFAULT_APPLICATION; }
        @Override public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
        @Override public Set<Property<?>> properties() { return Set.of(Properties.DEFAULT_APPLICATION_POSITION); }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }

        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Integer position;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (!Properties.DEFAULT_APPLICATION_POSITION.equals(key) || !(value instanceof Integer index)
                        || index < 0) return false;
                    position = index;
                    return true;
                }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
                @Override public boolean valid() { return position != null; }
                @Override public Node create() {
                    if (!valid()) throw new IllegalStateException("Missing default application position");
                    return new DefaultApplication(fragment, position);
                }
            };
        }
    }
}
