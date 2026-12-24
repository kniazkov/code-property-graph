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

/** A constructor definition, with no syntactically written return type. */
public final class Constructor implements Node {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new ConstructorType();

    private final Fragment fragment;
    private final Identifier identifier;
    private final List<Node> identifierNodes;
    private final List<Parameter> parameters;
    private final List<Node> parameterNodes;
    private final List<Node> suffixNodes;
    private final List<MemberInitializer> initializers;
    private final List<Node> initializerNodes;
    private final List<Node> bodyNodes;
    private final Map<Property<?>, Object> properties;

    /** Creates a constructor with ordered parameters, initializers and an explicit body block. */
    public Constructor(final Fragment fragment, final Identifier identifier,
                       final List<? extends Parameter> parameters,
                       final List<? extends MemberInitializer> initializers, final Block body) {
        this(fragment, identifier, parameters, initializers, body, NameOrder.ABSENT);
    }

    /** Creates a constructor and its optional preprocessed name coordinates. */
    public Constructor(final Fragment fragment, final Identifier identifier,
                       final List<? extends Parameter> parameters,
                       final List<? extends MemberInitializer> initializers, final Block body,
                       final NameOrder order) {
        this(fragment, identifier, parameters, initializers, body, order, null);
    }

    /** Creates a constructor owning one written parameter clause. */
    public Constructor(final Fragment fragment, final Identifier identifier, final FunctionSuffix suffix,
                       final List<? extends MemberInitializer> initializers, final Block body,
                       final NameOrder order) {
        this(fragment, identifier, List.of(), initializers, body, order, Objects.requireNonNull(suffix));
    }

    private Constructor(final Fragment fragment, final Identifier identifier,
                        final List<? extends Parameter> parameters,
                        final List<? extends MemberInitializer> initializers, final Block body,
                        final NameOrder order, final FunctionSuffix suffix) {
        this.fragment = fragment;
        this.identifier = Objects.requireNonNull(identifier, "identifier");
        this.identifierNodes = List.of(identifier);
        this.parameters = suffix == null ? List.copyOf(parameters) : suffix.parameters();
        this.parameterNodes = suffix == null ? List.copyOf(parameters) : List.of();
        this.suffixNodes = suffix == null ? List.of() : List.of(suffix);
        this.initializers = List.copyOf(initializers);
        this.initializerNodes = List.copyOf(initializers);
        this.bodyNodes = List.of(body);
        this.properties = order.properties(Map.of(), true);
    }

    /** Returns the written constructor name. */
    public String name() {
        return identifier.name();
    }

    /** Returns the written name token and its exact range. */
    public Identifier identifier() {
        return identifier;
    }

    /** Returns parameters in source order. */
    public List<Parameter> parameters() {
        return parameters;
    }

    public Optional<FunctionSuffix> suffix() {
        return suffixNodes.isEmpty() ? Optional.empty() : Optional.of((FunctionSuffix) suffixNodes.getFirst());
    }

    public boolean isVariadic() {
        return suffix().flatMap(FunctionSuffix::ellipsis).isPresent();
    }

    /** Returns initializers in written order, not semantic initialization order. */
    public List<MemberInitializer> initializers() {
        return initializers;
    }

    /** Returns the body block, even when it has no statements. */
    public Block body() {
        return (Block) bodyNodes.getFirst();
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
        return switch (tag) {
            case Identifiers.IDENTIFIER -> identifierNodes;
            case Identifiers.PARAMETER -> parameterNodes;
            case Identifiers.FUNCTION_SUFFIX -> suffixNodes;
            case Identifiers.INITIALIZER -> initializerNodes;
            case Identifiers.BODY -> bodyNodes;
            case null, default -> List.of();
        };
    }

    private static final class ConstructorType implements Type {

        private static final Set<Property<?>> KEYS = Set.of(Properties.TOKEN_ORDINAL, Properties.DECLARATION_ORDER);
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(Identifier.TYPE, Identifiers.IDENTIFIER)
            .list(Parameter.TYPE, Identifiers.PARAMETER)
            .optional(FunctionSuffix.TYPE, Identifiers.FUNCTION_SUFFIX)
            .list(MemberInitializer.TYPE, Identifiers.INITIALIZER)
            .required(Block.TYPE, Identifiers.BODY)
            .create();

        @Override
        public String name() {
            return Identifiers.CONSTRUCTOR;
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
        public Set<Property<?>> properties() {
            return KEYS;
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private final NameOrder.Builder order = new NameOrder.Builder(true);
                private Fragment fragment;
                private Identifier identifier;
                private List<Parameter> parameters = List.of();
                private FunctionSuffix suffix;
                private List<MemberInitializer> initializers = List.of();
                private Block body;

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    return order.set(key, value);
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (Identifiers.IDENTIFIER.equals(tag) && nodes.size() == 1
                        && nodes.getFirst() instanceof Identifier candidate) {
                        identifier = candidate;
                    } else if (Identifiers.PARAMETER.equals(tag)
                        && nodes.stream().allMatch(Parameter.class::isInstance)) {
                        parameters = nodes.stream().map(Parameter.class::cast).toList();
                    } else if (Identifiers.FUNCTION_SUFFIX.equals(tag)
                        && (nodes.isEmpty() || nodes.size() == 1 && nodes.getFirst() instanceof FunctionSuffix)) {
                        suffix = nodes.isEmpty() ? null : (FunctionSuffix) nodes.getFirst();
                    } else if (Identifiers.INITIALIZER.equals(tag)
                        && nodes.stream().allMatch(MemberInitializer.class::isInstance)) {
                        initializers = nodes.stream().map(MemberInitializer.class::cast).toList();
                    } else if (Identifiers.BODY.equals(tag) && nodes.size() == 1
                        && nodes.getFirst() instanceof Block candidate) {
                        body = candidate;
                    } else {
                        return false;
                    }
                    return true;
                }

                @Override
                public boolean valid() {
                    return identifier != null && body != null && order.valid() && (suffix == null || parameters.isEmpty());
                }

                @Override
                public Node create() {
                    return new Constructor(fragment, identifier, parameters, initializers, body, order.create(), suffix);
                }
            };
        }
    }
}
