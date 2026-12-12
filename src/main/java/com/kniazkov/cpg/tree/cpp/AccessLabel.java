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
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A written C++ access specifier and its colon, not a declaration. */
public final class AccessLabel implements Node {

    /** The C++ syntax type of an access label. */
    public static final Type TYPE = new LabelType();

    /** The three visibility keywords used as C++ access labels. */
    public enum Visibility {
        PRIVATE("private"), PROTECTED("protected"), PUBLIC("public");

        private final String spelling;

        Visibility(final String spelling) {
            this.spelling = spelling;
        }
    }

    private final Fragment fragment;
    private final Visibility visibility;
    private final Map<Property<?>, Object> properties;

    /** Creates one written label in an ordered member list. */
    public AccessLabel(final Fragment fragment, final Visibility visibility) {
        this.fragment = fragment;
        this.visibility = Objects.requireNonNull(visibility, "visibility");
        this.properties = Map.of(Properties.VISIBILITY, visibility.spelling);
    }

    /** Returns the access specified for declarations following the label. */
    public Visibility visibility() {
        return visibility;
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

    private static final class LabelType implements Type {

        private static final Set<Property<?>> KEYS = Set.of(Properties.VISIBILITY);
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

        @Override
        public String name() {
            return Identifiers.CPP_ACCESS_LABEL;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Set.of();
        }

        @Override
        public Set<Property<?>> properties() {
            return KEYS;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Visibility visibility;

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (Properties.VISIBILITY.equals(key)) {
                        for (final Visibility candidate : Visibility.values()) {
                            if (candidate.spelling.equals(value)) {
                                visibility = candidate;
                                return true;
                            }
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
                    return visibility != null;
                }

                @Override
                public Node create() {
                    if (!valid()) {
                        throw new IllegalStateException("An access label requires a visibility");
                    }
                    return new AccessLabel(fragment, visibility);
                }
            };
        }
    }
}
