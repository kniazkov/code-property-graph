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
 * A declarator: a single declared variable inside a {@link Declaration}.
 */
public final class Declarator implements Node {

    /**
     * The type of a declarator.
     */
    public static final Type TYPE = new DeclaratorType();

    private final Fragment fragment;
    private final String name;
    private final List<PointerSpecifier> pointers;
    private final List<Node> pointerNodes;
    private final List<Node> initializerNode;
    private final Map<Property<?>, Object> properties;

    /**
     * Creates a declarator.
     *
     * @param fragment the source fragment, or {@code null} if absent
     * @param name     the variable name
     */
    public Declarator(final Fragment fragment, final String name) {
        this(fragment, name, Collections.emptyList(), null);
    }

    /** Creates a declarator with its own pointer levels and optional initializer. */
    public Declarator(final Fragment fragment, final String name, final List<PointerSpecifier> pointers,
                      final Expression initializer) {
        this(fragment, name, pointers, initializer, NameOrder.ABSENT);
    }

    /** Creates a syntax occurrence with its optional preprocessed name coordinates. */
    public Declarator(final Fragment fragment, final String name, final List<PointerSpecifier> pointers,
                      final Expression initializer, final NameOrder order) {
        this.fragment = fragment;
        this.pointers = List.copyOf(pointers);
        this.pointerNodes = List.copyOf(this.pointers);
        this.initializerNode = initializer == null ? Collections.emptyList() : List.of(initializer);
        this.name = Objects.requireNonNull(name, "name");
        this.properties = order.properties(Map.of(Properties.NAME, name), true);
    }

    /**
     * Returns the variable name.
     *
     * @return the variable name
     */
    public String name() {
        return name;
    }

    /** Returns pointer levels in their written order, from the base type outwards. */
    public List<PointerSpecifier> pointers() {
        return pointers;
    }

    /** Returns the explicit initializer, if any. */
    public Optional<Expression> initializer() {
        return initializerNode.isEmpty() ? Optional.empty() : Optional.of((Expression) initializerNode.getFirst());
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
        if (Identifiers.POINTER.equals(tag)) {
            return pointerNodes;
        }
        if (Identifiers.INITIALIZER.equals(tag)) {
            return initializerNode;
        }
        return Collections.emptyList();
    }

    /**
     * The type descriptor of a declarator.
     */
    private static final class DeclaratorType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(PointerSpecifier.TYPE, Identifiers.POINTER)
            .optional(ExpressionType.INSTANCE, Identifiers.INITIALIZER)
            .create();
        private static final Set<AbstractType> PARENTS = Set.of(InitDeclaratorOccurrenceType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.NAME, Properties.TOKEN_ORDINAL, Properties.DECLARATION_ORDER);

        @Override
        public String name() {
            return Identifiers.DECLARATOR;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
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
            return new DeclaratorBuilder();
        }
    }

    /**
     * Builds a declarator.
     */
    public static final class DeclaratorBuilder implements Builder {

        private final NameOrder.Builder order = new NameOrder.Builder(true);
        private Fragment fragment;
        private String name;
        private List<PointerSpecifier> pointers = Collections.emptyList();
        private Expression initializer;

        /**
         * Sets the variable name.
         *
         * @param name the variable name
         * @return this builder
         */
        public DeclaratorBuilder setName(final String name) {
            this.name = Objects.requireNonNull(name, "name");
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            if (order.set(key, value)) {
                return true;
            }
            if (!Properties.NAME.equals(key) || !Properties.NAME.valueType().isInstance(value)) {
                return false;
            }
            this.name = Properties.NAME.valueType().cast(value);
            return true;
        }

        @Override
        public boolean setChildren(final String tag, final List<Node> nodes) {
            if (Identifiers.POINTER.equals(tag)) {
                final var parsed = new ArrayList<PointerSpecifier>(nodes.size());
                for (final Node node : nodes) {
                    if (!(node instanceof PointerSpecifier pointer)) {
                        return false;
                    }
                    parsed.add(pointer);
                }
                pointers = List.copyOf(parsed);
                return true;
            }
            if (!Identifiers.INITIALIZER.equals(tag)) {
                return false;
            }
            if (nodes.isEmpty()) {
                initializer = null;
                return true;
            }
            if (nodes.size() != 1 || !(nodes.getFirst() instanceof Expression expression)) {
                return false;
            }
            initializer = expression;
            return true;
        }

        @Override
        public boolean valid() {
            return name != null && order.valid();
        }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException("Declarator requires a name");
            }
            return new Declarator(fragment, name, pointers, initializer, order.create());
        }
    }
}
