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
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.StatementType;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A named C++ class, struct or union occurrence; a standalone declaration includes its semicolon. */
public final class CppClass implements Statement {

    /** The C++ syntax type of a named class occurrence. */
    public static final Type TYPE = new ClassType();

    /** Written class key, independent of canonical type identity. */
    public enum Key {
        CLASS("class"), STRUCT("struct"), UNION("union");
        private final String spelling;

        Key(final String spelling) {
            this.spelling = spelling;
        }

        /** Returns the keyword used in source. */
        public String spelling() {
            return spelling;
        }
    }

    private final Fragment fragment;
    private final Key key;
    private final boolean definition;
    private final String name;
    private final List<Node> members;
    private final Map<Property<?>, Object> properties;

    /** Creates a class with its written member declarations and access labels in source order. */
    public CppClass(final Fragment fragment, final String name, final List<? extends Node> members) {
        this(fragment, name, members, NameOrder.ABSENT);
    }

    /** Creates a syntax occurrence with its optional preprocessed name coordinates. */
    public CppClass(final Fragment fragment, final String name, final List<? extends Node> members, final NameOrder order) {
        this(fragment, name, members, order, Key.CLASS, true);
    }

    /** Creates an explicitly keyed named declaration or definition. */
    public CppClass(final Fragment fragment, final String name, final List<? extends Node> members,
                    final NameOrder order, final Key key, final boolean definition) {
        this.fragment = fragment;
        this.key = Objects.requireNonNull(key, "key");
        this.definition = definition;
        this.name = Objects.requireNonNull(name, "name");
        this.members = List.copyOf(members);
        if (!validMembers(this.members) || !definition && !this.members.isEmpty()) {
            throw new IllegalArgumentException("Unsupported class member");
        }
        final Map<Property<?>, Object> written = new HashMap<>();
        written.put(Properties.NAME, name);
        // Old graphs omit both properties and thus still mean a class with a body.
        if (key != Key.CLASS) written.put(Properties.CLASS_KEY, key.spelling());
        if (!definition) written.put(Properties.FORWARD_DECLARATION, true);
        this.properties = order.properties(written, true);
    }

    /** Returns the written class name. */
    public String name() {
        return name;
    }

    /** Returns the explicitly written class key. */
    public Key key() {
        return key;
    }

    /** Whether this occurrence has a body, including an empty body. */
    public boolean isDefinition() {
        return definition;
    }

    /** Returns the access before the first label. */
    public AccessLabel.Visibility defaultVisibility() {
        // No implicit access label is manufactured for the default.
        return key == Key.CLASS ? AccessLabel.Visibility.PRIVATE : AccessLabel.Visibility.PUBLIC;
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
        private static final Set<Property<?>> KEYS = Set.of(Properties.NAME, Properties.TOKEN_ORDINAL, Properties.DECLARATION_ORDER,
            Properties.CLASS_KEY, Properties.FORWARD_DECLARATION);
        private static final Set<AbstractType> PARENTS = Set.of(DeclarationOccurrenceType.INSTANCE, StatementType.INSTANCE, CppClassSpecifierType.INSTANCE);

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
                private Key classKey = Key.CLASS;
                private boolean hasBody = true;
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
                    if (Properties.CLASS_KEY.equals(key) && value instanceof String keyword) {
                        for (final Key candidate : Key.values()) {
                            if (candidate.spelling().equals(keyword)) {
                                classKey = candidate;
                                return true;
                            }
                        }
                    }
                    if (Properties.FORWARD_DECLARATION.equals(key) && value instanceof Boolean forward) {
                        hasBody = !forward;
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
                    return name != null && order.valid() && (hasBody || members.isEmpty());
                }

                @Override
                public Node create() {
                    if (!valid()) {
                        throw new IllegalStateException("A class requires a name");
                    }
                    return new CppClass(fragment, name, members, order.create(), classKey, hasBody);
                }
            };
        }
    }
}
