/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Recovery metadata only: the written placement groups are not executable operand nodes. */
public final class OpaquePlacementNew implements Expression {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;
    private final List<PlacementGroup> groups;
    private final List<Node> groupNodes;

    public OpaquePlacementNew(final Fragment fragment, final List<PlacementGroup> groups) {
        if (groups.size() < 2 || groups.size() > 3) {
            throw new IllegalArgumentException("Placement-new recovery requires two or three actual groups");
        }
        this.fragment = fragment;
        this.groups = List.copyOf(groups);
        this.groupNodes = List.copyOf(groups);
    }

    public PlacementGroup placementGroup() { return groups.getFirst(); }
    public PlacementGroup targetGroup() { return groups.get(1); }
    public Optional<PlacementGroup> initializerGroup() {
        return groups.size() == 3 ? Optional.of(groups.getLast()) : Optional.empty();
    }
    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        return Identifiers.PLACEMENT_GROUP.equals(tag) ? groupNodes : List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(PlacementGroup.TYPE, Identifiers.PLACEMENT_GROUP).create();
        @Override public String name() { return Identifiers.CPP_OPAQUE_PLACEMENT_NEW; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private List<PlacementGroup> groups = List.of();
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (!Identifiers.PLACEMENT_GROUP.equals(tag) || nodes.size() < 2 || nodes.size() > 3
                        || nodes.stream().anyMatch(node -> !(node instanceof PlacementGroup))) return false;
                    groups = nodes.stream().map(PlacementGroup.class::cast).toList();
                    return true;
                }
                @Override public boolean valid() { return groups.size() >= 2 && groups.size() <= 3; }
                @Override public Node create() { return new OpaquePlacementNew(fragment, groups); }
            };
        }
    }
}
