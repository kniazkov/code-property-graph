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

/** A written constructor initializer with an unresolved target name and ordered arguments. */
public final class MemberInitializer implements Node {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new InitializerType();

    private final Fragment fragment;
    private final Identifier identifier;
    private final List<Node> identifierNodes;
    private final List<Expression> arguments;
    private final List<Node> argumentNodes;

    /** Creates an initializer whose fragment includes its argument delimiters. */
    public MemberInitializer(final Fragment fragment, final Identifier identifier,
                             final List<? extends Expression> arguments) {
        this.fragment = fragment;
        this.identifier = Objects.requireNonNull(identifier, "identifier");
        this.identifierNodes = List.of(identifier);
        this.arguments = List.copyOf(arguments);
        this.argumentNodes = List.copyOf(arguments);
    }

    /** Returns the written name, without resolving a declaration. */
    public String name() {
        return identifier.name();
    }

    /** Returns the identifier token with a range independent of the whole initializer. */
    public Identifier identifier() {
        return identifier;
    }

    /** Returns arguments in source order. */
    public List<Expression> arguments() {
        return arguments;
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
        return Map.of();
    }

    @Override
    public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.IDENTIFIER -> identifierNodes;
            case Identifiers.ARGUMENT -> argumentNodes;
            case null, default -> List.of();
        };
    }

    private static final class InitializerType implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(Identifier.TYPE, Identifiers.IDENTIFIER).list(ExpressionType.INSTANCE, Identifiers.ARGUMENT)
            .create();

        @Override
        public String name() {
            return Identifiers.MEMBER_INITIALIZER;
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
            return new Builder() {
                private Fragment fragment;
                private Identifier identifier;
                private List<Expression> arguments = List.of();

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    return false;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (Identifiers.IDENTIFIER.equals(tag) && nodes.size() == 1
                        && nodes.getFirst() instanceof Identifier candidate) {
                        identifier = candidate;
                        return true;
                    }
                    if (Identifiers.ARGUMENT.equals(tag) && nodes.stream().allMatch(Expression.class::isInstance)) {
                        arguments = nodes.stream().map(Expression.class::cast).toList();
                        return true;
                    }
                    return false;
                }

                @Override
                public boolean valid() {
                    return identifier != null;
                }

                @Override
                public Node create() {
                    return new MemberInitializer(fragment, identifier, arguments);
                }
            };
        }
    }
}
