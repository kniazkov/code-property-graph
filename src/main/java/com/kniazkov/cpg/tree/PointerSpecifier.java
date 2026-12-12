/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** One written pointer level, not a resolved pointer type. */
public final class PointerSpecifier implements Node {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new PointerSpecifierType();

    private static final Map<Property<?>, Object> QUALIFIED = Map.of(Properties.CONST, true);

    private final Fragment fragment;
    private final boolean constQualified;

    /** Creates a pointer level and records whether this particular star is const-qualified. */
    public PointerSpecifier(final Fragment fragment, final boolean constQualified) {
        this.fragment = fragment;
        this.constQualified = constQualified;
    }

    /** Returns whether this pointer level is const-qualified. */
    public boolean isConst() {
        return constQualified;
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
        return constQualified ? QUALIFIED : Collections.emptyMap();
    }

    @Override
    public List<Node> children(final String tag) {
        return Collections.emptyList();
    }

    private static final class PointerSpecifierType implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.CONST);

        @Override
        public String name() {
            return Identifiers.POINTER;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Collections.emptySet();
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
                private Fragment fragment;
                private boolean constQualified;

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (!Properties.CONST.equals(key) || !(value instanceof Boolean qualifier)) {
                        return false;
                    }
                    constQualified = qualifier;
                    return true;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    return false;
                }

                @Override
                public boolean valid() {
                    return true;
                }

                @Override
                public Node create() {
                    return new PointerSpecifier(fragment, constQualified);
                }
            };
        }
    }
}
