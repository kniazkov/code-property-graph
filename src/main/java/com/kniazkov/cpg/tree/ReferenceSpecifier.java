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

/** A written C++03 reference prefix. Direct cv qualification is not part of its grammar. */
public final class ReferenceSpecifier implements DeclaratorOperator {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;

    public ReferenceSpecifier(final Fragment fragment) { this.fragment = fragment; }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) { return List.of(); }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(DeclaratorOperatorType.INSTANCE);
        @Override public String name() { return Identifiers.REFERENCE_SPECIFIER; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
                @Override public boolean valid() { return true; }
                @Override public Node create() { return new ReferenceSpecifier(fragment); }
            };
        }
    }
}
