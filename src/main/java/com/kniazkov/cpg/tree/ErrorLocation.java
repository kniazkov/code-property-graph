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

/** The precise syntax failure site, separate from its enclosing discarded declaration. */
public record ErrorLocation(Fragment range) implements Node {
    public static final Type TYPE = new LocationType();

    public ErrorLocation {
        Objects.requireNonNull(range, "range");
    }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.of(range); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) { return List.of(); }

    private static final class LocationType implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

        @Override public String name() { return Identifiers.ERROR_LOCATION; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;

                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
                @Override public boolean valid() { return fragment != null; }
                @Override public Node create() {
                    if (!valid()) {
                        throw new IllegalStateException("ErrorLocation requires a fragment");
                    }
                    return new ErrorLocation(fragment);
                }
            };
        }
    }
}
