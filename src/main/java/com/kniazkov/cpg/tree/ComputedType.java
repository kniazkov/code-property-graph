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

/** A detached semantic type; syntax nodes retain their own tree descriptors. */
public final class ComputedType implements Node {

    /** Descriptor used to serialize a computed type node. */
    public static final Type TYPE = new Descriptor();

    /** Stable serialized type kinds. Related types and declarations are graph edges. */
    public enum Kind {
        INT, BOOL, VOID, DOUBLE, POINTER, CLASS, UNSIGNED_INT, LONG, UNSIGNED_LONG, CHAR, WCHAR_T, FLOAT, LONG_DOUBLE,
        SIGNED_CHAR, UNSIGNED_CHAR, SHORT, UNSIGNED_SHORT
    }

    private final Kind kind;
    private final Map<Property<?>, Object> properties;

    /** Creates a type node. Use the analysis type pool to share canonical instances. */
    public ComputedType(final Kind kind) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.properties = Map.of(Properties.TYPE_KIND, kind.name());
    }

    /** Returns the computed type kind. */
    public Kind kind() {
        return kind;
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.empty();
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return List.of();
    }

    private static final class Descriptor implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.TYPE_KIND);

        @Override
        public String name() {
            return Identifiers.COMPUTED_TYPE;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Set.of();
        }

        @Override
        public Set<Property<?>> properties() {
            return PROPERTIES;
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private Kind kind;

                @Override
                public void setFragment(final Fragment fragment) {
                    throw new IllegalArgumentException("A computed type does not own source text");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (Properties.TYPE_KIND.equals(key) && value instanceof String text) {
                        try {
                            kind = Kind.valueOf(text);
                            return true;
                        } catch (final IllegalArgumentException unknown) {
                            return false;
                        }
                    }
                    return false;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    return false;
                }

                @Override
                public boolean valid() {
                    return kind != null;
                }

                @Override
                public Node create() {
                    return new ComputedType(kind);
                }
            };
        }
    }
}
