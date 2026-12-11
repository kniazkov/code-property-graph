/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A declaration statement: a type name and a list of declarators.
 */
public final class Declaration implements Statement {

    /**
     * The type of a declaration statement.
     */
    public static final Type TYPE = new DeclarationType();

    private static final String TYPE_NAME = "type";
    private static final String DECLARATOR = "declarator";
    private static final List<Node> NO_CHILDREN = Collections.emptyList();

    private final Optional<Fragment> fragment;
    private final String typeName;
    private final List<Declarator> declarators;
    private final List<Node> childNodes;
    private final Map<String, String> properties;

    /**
     * Creates a declaration.
     *
     * @param fragment    the optional source fragment
     * @param typeName    the declared type name
     * @param declarators the declarators
     */
    public Declaration(
        final Optional<Fragment> fragment,
        final String typeName,
        final List<Declarator> declarators
    ) {
        this.fragment = Objects.requireNonNull(fragment, "fragment");
        this.typeName = Objects.requireNonNull(typeName, "typeName");
        this.declarators = List.copyOf(Objects.requireNonNull(declarators, "declarators"));
        final List<Node> nodes = new ArrayList<>(this.declarators.size());
        nodes.addAll(this.declarators);
        this.childNodes = Collections.unmodifiableList(nodes);
        this.properties = Map.of(TYPE_NAME, typeName);
    }

    /**
     * Returns the declared type name.
     *
     * @return the declared type name
     */
    public String typeName() {
        return typeName;
    }

    /**
     * Returns the declarators.
     *
     * @return an immutable list of declarators
     */
    public List<Declarator> declarators() {
        return declarators;
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return fragment;
    }

    @Override
    public Map<String, String> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        if (DECLARATOR.equals(tag)) {
            return childNodes;
        }
        return NO_CHILDREN;
    }

    /**
     * The type descriptor of a declaration statement.
     */
    private static final class DeclarationType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(Declarator.TYPE, DECLARATOR)
            .create();

        private static final Set<AbstractType> PARENTS = Set.of(StatementType.INSTANCE);

        @Override
        public String name() {
            return "declaration";
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new DeclarationBuilder();
        }
    }

    /**
     * Builds a declaration statement.
     */
    public static final class DeclarationBuilder implements Builder {

        private Optional<Fragment> fragment = Optional.empty();
        private String typeName;
        private List<Declarator> declarators;

        /**
         * Sets the declared type name.
         *
         * @param typeName the declared type name
         * @return this builder
         */
        public DeclarationBuilder setTypeName(final String typeName) {
            this.typeName = Objects.requireNonNull(typeName, "typeName");
            return this;
        }

        /**
         * Sets the declarators.
         *
         * @param declarators the declarators
         * @return this builder
         */
        public DeclarationBuilder setDeclarators(final List<Declarator> declarators) {
            this.declarators = List.copyOf(Objects.requireNonNull(declarators, "declarators"));
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Optional.of(fragment);
        }

        @Override
        public boolean setProperty(final String key, final String value) {
            if (!TYPE_NAME.equals(key) || value == null) {
                return false;
            }
            this.typeName = value;
            return true;
        }

        @Override
        public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!DECLARATOR.equals(tag)) {
                return false;
            }
            final List<Declarator> result = new ArrayList<>(nodes.size());
            for (final Node node : nodes) {
                if (!(node instanceof Declarator declarator)) {
                    return false;
                }
                result.add(declarator);
            }
            this.declarators = List.copyOf(result);
            return true;
        }

        @Override
        public boolean valid() {
            return typeName != null && declarators != null;
        }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException(
                    "Declaration requires a type name and declarators"
                );
            }
            return new Declaration(fragment, typeName, declarators);
        }
    }
}
