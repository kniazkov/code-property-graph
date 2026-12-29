/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.DeclarationOccurrenceType;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A C++ definition written with the class key, including its terminating semicolon. */
public final class CppClass implements Node {

    /** The C++ syntax type of a class definition. */
    public static final Type TYPE = new ClassType();

    private final Fragment fragment;
    private final String name;
    private final List<Node> members;
    private final Map<Property<?>, Object> properties;

    /** Creates a class with its written member declarations and access labels in source order. */
    public CppClass(final Fragment fragment, final String name, final List<? extends Node> members) {
        this(fragment, name, members, NameOrder.ABSENT);
    }

    /** Creates a syntax occurrence with its optional preprocessed name coordinates. */
    public CppClass(final Fragment fragment, final String name, final List<? extends Node> members, final NameOrder order) {
        this.fragment = fragment;
        this.name = Objects.requireNonNull(name, "name");
        this.members = List.copyOf(members);
        if (!validMembers(this.members)) {
            throw new IllegalArgumentException("Unsupported class member");
        }
        this.properties = order.properties(Map.of(Properties.NAME, name), true);
    }

    /** Returns the written class name. */
    public String name() {
        return name;
    }

    /** Returns the access before the first label. */
    public AccessLabel.Visibility defaultVisibility() {
        // Only definitions with the class key have this default; no implicit label is written.
        return AccessLabel.Visibility.PRIVATE;
    }

    /** Returns declarations and labels interleaved as written. */
    public List<Node> members() {
        return members;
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
        return Identifiers.MEMBER.equals(tag) ? members : List.of();
    }

    private static boolean validMembers(final List<? extends Node> members) {
        return members.stream().allMatch(node -> node instanceof Declaration || node instanceof ErrorDeclaration
            || node instanceof Function || node instanceof Constructor || node instanceof AccessLabel);
    }

    private static final class ClassType implements Type {

        // A single list lets JSON and cloning preserve the position of each access transition.
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(NodeType.INSTANCE, Identifiers.MEMBER).create();
        private static final Set<Property<?>> KEYS = Set.of(Properties.NAME, Properties.TOKEN_ORDINAL, Properties.DECLARATION_ORDER);
        private static final Set<AbstractType> PARENTS = Set.of(DeclarationOccurrenceType.INSTANCE);

        @Override
        public String name() {
            return Identifiers.CPP_CLASS;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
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
                private final NameOrder.Builder order = new NameOrder.Builder(true);
                private Fragment fragment;
                private String name;
                private List<Node> members = List.of();

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (order.set(key, value)) {
                        return true;
                    }
                    if (Properties.NAME.equals(key) && value instanceof String candidate) {
                        name = candidate;
                        return true;
                    }
                    return false;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (!Identifiers.MEMBER.equals(tag) || !validMembers(nodes)) {
                        return false;
                    }
                    members = List.copyOf(nodes);
                    return true;
                }

                @Override
                public boolean valid() {
                    return name != null && order.valid();
                }

                @Override
                public Node create() {
                    if (!valid()) {
                        throw new IllegalStateException("A class requires a name");
                    }
                    return new CppClass(fragment, name, members, order.create());
                }
            };
        }
    }
}
