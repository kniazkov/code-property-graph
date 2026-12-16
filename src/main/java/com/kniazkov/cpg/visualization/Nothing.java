/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.visualization;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The isolated vertex of an empty drawing. It never enters the parsed graph or JSON. */
final class Nothing implements Node {
    static final Nothing INSTANCE = new Nothing();
    private Nothing() { }

    private static final Type TYPE = new Type() {
        public String name() { return "∅"; }
        public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
        public Set<ChildDescriptor> children() { return Set.of(); }
        public Builder builder() {
            return new Builder() {
                public void setFragment(Fragment value) { throw new UnsupportedOperationException("Nothing has no location"); }
                public <T> boolean setProperty(Property<T> key, T value) { return false; }
                public boolean setChildren(String tag, List<Node> nodes) { return false; }
                public boolean valid() { return true; }
                public Node create() { return INSTANCE; }
            };
        }
    };

    public Type type() { return TYPE; }
    public Map<Property<?>, Object> properties() { return Map.of(); }
    public List<Node> children(String tag) { return List.of(); }
    public Optional<Fragment> fragment() { return Optional.empty(); }
}
