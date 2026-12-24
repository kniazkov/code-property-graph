/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Physical metadata for one actual parenthesized group; a mixed-source group is rangeless. */
public record PlacementGroup(Fragment range) implements Node {
    public static final Type TYPE = new Descriptor();
    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(range); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) { return List.of(); }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        @Override public String name() { return Identifiers.CPP_PLACEMENT_GROUP; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
                @Override public boolean valid() { return true; }
                @Override public Node create() { return new PlacementGroup(fragment); }
            };
        }
    }
}
