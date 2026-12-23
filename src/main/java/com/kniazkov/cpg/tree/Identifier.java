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

/** A written identifier token, without an implied declaration or reference. */
public final class Identifier implements Node {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new IdentifierType();

    private final Fragment fragment;
    private final String name;
    private final Map<Property<?>, Object> properties;

    /** Creates a syntax token with its own source range. */
    public Identifier(final Fragment fragment, final String name) {
        this(fragment, name, NameOrder.ABSENT);
    }

    /** Creates a syntax occurrence with its optional preprocessed name coordinates. */
    public Identifier(final Fragment fragment, final String name, final NameOrder order) {
        this.fragment = fragment;
        this.name = Objects.requireNonNull(name, "name");
        this.properties = order.properties(Map.of(Properties.NAME, name), false);
    }

    /** Returns the written identifier spelling. */
    public String name() {
        return name;
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return List.of();
    }

    private static final class IdentifierType implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.NAME, Properties.TOKEN_ORDINAL);

        @Override
        public String name() {
            return Identifiers.IDENTIFIER;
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
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private final NameOrder.Builder order = new NameOrder.Builder(false);
                private Fragment fragment;
                private String name;

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (order.set(key, value)) {
                        return true;
                    }
                    if (Properties.NAME.equals(key) && value instanceof String text) {
                        name = text;
                        return true;
                    }
                    return false;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    return false;
                }

                @Override
                public boolean valid() {
                    return name != null && order.valid();
                }

                @Override
                public Node create() {
                    return new Identifier(fragment, name, order.create());
                }
            };
        }
    }
}
