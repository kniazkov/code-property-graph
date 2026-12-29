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

/** A detached position in a canonical function type, not a written parameter declaration. */
public final class FunctionTypeParameter implements Node {
    public static final Type TYPE = new Descriptor();

    private final int position;
    private final Map<Property<?>, Object> properties;

    /** Zero-based position, independent of the parameter's spelling or occurrence. */
    public FunctionTypeParameter(final int position) {
        if (position < 0) throw new IllegalArgumentException("Negative function parameter position");
        this.position = position;
        this.properties = Map.of(Properties.FUNCTION_PARAMETER_POSITION, position);
    }

    public int position() { return position; }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.empty(); }
    @Override public Map<Property<?>, Object> properties() { return properties; }
    @Override public List<Node> children(final String tag) { return List.of(); }

    private static final class Descriptor implements Type {
        @Override public String name() { return Identifiers.FUNCTION_TYPE_PARAMETER; }
        @Override public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
        @Override public Set<Property<?>> properties() { return Set.of(Properties.FUNCTION_PARAMETER_POSITION); }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }

        @Override
        public Builder builder() {
            return new Builder() {
                private Integer position;
                @Override public void setFragment(final Fragment fragment) {
                    throw new IllegalArgumentException("A function type parameter has no source text");
                }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (Properties.FUNCTION_PARAMETER_POSITION.equals(key) && value instanceof Integer index && index >= 0) {
                        position = index;
                        return true;
                    }
                    return false;
                }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
                @Override public boolean valid() { return position != null; }
                @Override public Node create() {
                    if (!valid()) throw new IllegalStateException("Missing function parameter position");
                    return new FunctionTypeParameter(position);
                }
            };
        }
    }
}
