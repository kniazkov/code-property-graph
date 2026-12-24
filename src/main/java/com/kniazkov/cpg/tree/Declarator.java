/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator;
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
    private final List<DeclaratorOperator> operators;
    private final DeclaratorOperators local;
    private final List<ArraySpecifier> arrays;
    private final List<Node> arrayNodes;
    private final List<DeclaratorModifier> modifiers;
    private final List<Node> groupNodes;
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
        this(fragment, name, pointers, null, initializer, order);
    }

    /** Creates a declarator with its recursive written grouping and single declared name. */
    public Declarator(final Fragment fragment, final String name, final List<? extends DeclaratorOperator> operators,
                      final ParenthesizedDeclarator group, final Expression initializer, final NameOrder order) {
        this(fragment, name, operators, group, List.of(), initializer, order);
    }

    /** Creates a declarator with both written prefix and direct suffix modifiers. */
    public Declarator(final Fragment fragment, final String name, final List<? extends DeclaratorOperator> operators,
                      final ParenthesizedDeclarator group, final List<ArraySpecifier> arrays,
                      final Expression initializer, final NameOrder order) {
        this.fragment = fragment;
        this.local = new DeclaratorOperators(operators);
        this.groupNodes = group == null ? List.of() : List.of(group);
        this.arrays = List.copyOf(arrays);
        this.arrayNodes = List.copyOf(this.arrays);
        final var semantic = new ArrayList<DeclaratorModifier>(local.operators());
        // In each level the rightmost suffix applies to the base first;
        // grouping then moves interpretation to the next inner level.
        semantic.addAll(this.arrays.reversed());
        for (ParenthesizedDeclarator current = group; current != null; current = current.group().orElse(null)) {
            semantic.addAll(current.operators());
            semantic.addAll(current.arrays().reversed());
        }
        this.modifiers = List.copyOf(semantic);
        // Each prefix applies to the incoming base before the nested form. Flatten only
        // the public semantic projection, never the structural child roles.
        if (group == null) {
            this.operators = local.operators();
            this.pointers = local.pointers();
        } else {
            final var levels = new ArrayList<DeclaratorOperator>(local.operators());
            for (ParenthesizedDeclarator current = group; current != null; current = current.group().orElse(null)) {
                levels.addAll(current.operators());
            }
            this.operators = List.copyOf(levels);
            this.pointers = this.operators.stream().filter(PointerSpecifier.class::isInstance).map(PointerSpecifier.class::cast).toList();
        }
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

    /** Pointer occurrences outside all grouping parentheses. */
    public List<PointerSpecifier> localPointers() { return local.pointers(); }

    /** All prefix operators, in base-to-name order, including those inside groups. */
    public List<DeclaratorOperator> operators() { return operators; }

    /** Only operators at this level, outside any grouping. */
    public List<DeclaratorOperator> localOperators() { return local.operators(); }

    /** Direct array suffixes at this level, in source order. */
    public List<ArraySpecifier> arrays() { return arrays; }

    /** Complete type construction order, including reversed suffixes and nested grouping. */
    public List<DeclaratorModifier> modifiers() { return modifiers; }

    /** The outer grouping of the direct declarator, if written. */
    public Optional<ParenthesizedDeclarator> group() {
        return groupNodes.isEmpty() ? Optional.empty() : Optional.of((ParenthesizedDeclarator) groupNodes.getFirst());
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
        if (Identifiers.POINTER.equals(tag) || Identifiers.DECLARATOR_OPERATOR.equals(tag)) {
            return local.children(tag);
        }
        if (Identifiers.CPP_PARENTHESIZED_DECLARATOR.equals(tag)) {
            return groupNodes;
        }
        if (Identifiers.ARRAY_SPECIFIER.equals(tag)) {
            return arrayNodes;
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
            .list(DeclaratorOperatorType.INSTANCE, Identifiers.DECLARATOR_OPERATOR)
            .optional(ParenthesizedDeclarator.TYPE, Identifiers.CPP_PARENTHESIZED_DECLARATOR)
            .list(ArraySpecifier.TYPE, Identifiers.ARRAY_SPECIFIER)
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
        private final DeclaratorOperators.Builder operators = new DeclaratorOperators.Builder();
        private Expression initializer;
        private ParenthesizedDeclarator group;
        private List<ArraySpecifier> arrays = List.of();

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
            if (Identifiers.POINTER.equals(tag) || Identifiers.DECLARATOR_OPERATOR.equals(tag)) {
                return operators.setChildren(tag, nodes);
            }
            if (Identifiers.CPP_PARENTHESIZED_DECLARATOR.equals(tag)) {
                if (nodes.isEmpty()) {
                    group = null;
                    return true;
                }
                if (nodes.size() != 1 || !(nodes.getFirst() instanceof ParenthesizedDeclarator parsed)) {
                    return false;
                }
                group = parsed;
                return true;
            }
            if (Identifiers.ARRAY_SPECIFIER.equals(tag)) {
                final var parsed = new ArrayList<ArraySpecifier>(nodes.size());
                for (final Node node : nodes) {
                    if (!(node instanceof ArraySpecifier array)) {
                        return false;
                    }
                    parsed.add(array);
                }
                arrays = List.copyOf(parsed);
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
            return new Declarator(fragment, name, operators.create(), group, arrays, initializer, order.create());
        }
    }
}
