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
public final class PointerSpecifier implements DeclaratorOperator {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new PointerSpecifierType();

    private static final Map<Property<?>, Object> CONST_PROPERTIES = Map.of(Properties.CONST, true);
    private static final Map<Property<?>, Object> VOLATILE_PROPERTIES = Map.of(Properties.VOLATILE, true);
    private static final Map<Property<?>, Object> BOTH_PROPERTIES = Map.of(Properties.CONST, true, Properties.VOLATILE, true);

    private final Fragment fragment;
    private final CvQualifiers qualifiers;

    /** Creates a pointer level and records whether this particular star is const-qualified. */
    public PointerSpecifier(final Fragment fragment, final boolean constQualified) {
        this(fragment, CvQualifiers.of(constQualified, false));
    }

    /** Creates one written pointer level with its own qualifier set. */
    public PointerSpecifier(final Fragment fragment, final CvQualifiers qualifiers) {
        this.fragment = fragment;
        this.qualifiers = Objects.requireNonNull(qualifiers, "qualifiers");
    }

    /** Returns whether this pointer level is const-qualified. */
    public boolean isConst() {
        return qualifiers.isConst();
    }

    public boolean isVolatile() {
        return qualifiers.isVolatile();
    }

    public CvQualifiers qualifiers() {
        return qualifiers;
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
        return switch (qualifiers) {
            case NONE -> Collections.emptyMap();
            case CONST -> CONST_PROPERTIES;
            case VOLATILE -> VOLATILE_PROPERTIES;
            case CONST_VOLATILE -> BOTH_PROPERTIES;
        };
    }

    @Override
    public List<Node> children(final String tag) {
        return Collections.emptyList();
    }

    private static final class PointerSpecifierType implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(DeclaratorOperatorType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.CONST, Properties.VOLATILE);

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
                private boolean volatileQualified;

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (!(value instanceof Boolean qualifier)) {
                        return false;
                    }
                    if (Properties.CONST.equals(key)) {
                        constQualified = qualifier;
                    } else if (Properties.VOLATILE.equals(key)) {
                        volatileQualified = qualifier;
                    } else {
                        return false;
                    }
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
                    return new PointerSpecifier(fragment, CvQualifiers.of(constQualified, volatileQualified));
                }
            };
        }
    }
}
