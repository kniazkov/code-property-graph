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

/** Represents two C++ condition parses of one source range, before name lookup. */
public final class AmbiguousCondition implements AlternativeNode {

    /** The C++-specific syntax type of this node. */
    public static final Type TYPE = new AmbiguousConditionType();

    private final Fragment fragment;
    private final Declaration declaration;
    private final Expression expression;
    private final List<Node> declarationChild;
    private final List<Node> expressionChild;
    private final List<Node> alternatives;

    /** Creates an unresolved occurrence from independently parsed alternatives. */
    public AmbiguousCondition(final Fragment fragment, final Declaration declaration,
                              final Expression expression) {
        if (!valid(fragment, declaration, expression)) {
            throw new IllegalArgumentException("Condition alternatives require one initialized declaration and the same written range");
        }
        this.fragment = fragment;
        this.declaration = declaration;
        this.expression = expression;
        this.declarationChild = List.of(declaration);
        this.expressionChild = List.of(expression);
        this.alternatives = List.of(declaration, expression);
    }

    private static boolean valid(final Fragment fragment, final Declaration declaration, final Expression expression) {
        return declaration != null && expression != null && ControlStatement.validConditionDeclaration(declaration)
            && Objects.equals(fragment, declaration.fragment().orElse(null))
            && Objects.equals(fragment, expression.fragment().orElse(null));
    }

    /** Returns the declaration alternative. */
    public Declaration declaration() {
        return declaration;
    }

    /** Returns the expression alternative. */
    public Expression expression() {
        return expression;
    }

    /** Returns both alternatives, declaration first. */
    @Override
    public List<Node> alternatives() {
        return alternatives;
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
        if (Identifiers.DECLARATION.equals(tag)) {
            return declarationChild;
        }
        if (Identifiers.EXPRESSION.equals(tag)) {
            return expressionChild;
        }
        return List.of();
    }

    private static final class AmbiguousConditionType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(Declaration.TYPE, Identifiers.DECLARATION)
            .required(ExpressionType.INSTANCE, Identifiers.EXPRESSION)
            .create();
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

        @Override
        public String name() {
            return Identifiers.CPP_AMBIGUOUS_CONDITION;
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
                private Declaration declaration;
                private Expression expression;

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    return false;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> children) {
                    if (children.size() != 1) {
                        return false;
                    }
                    final Node child = children.getFirst();
                    if (Identifiers.DECLARATION.equals(tag) && child instanceof Declaration candidate) {
                        declaration = candidate;
                    } else if (Identifiers.EXPRESSION.equals(tag) && child instanceof Expression candidate) {
                        expression = candidate;
                    } else {
                        return false;
                    }
                    return true;
                }

                @Override
                public boolean valid() {
                    return AmbiguousCondition.valid(fragment, declaration, expression);
                }

                @Override
                public Node create() {
                    if (!valid()) {
                        throw new IllegalStateException("An ambiguous condition requires two compatible alternatives");
                    }
                    return new AmbiguousCondition(fragment, declaration, expression);
                }
            };
        }
    }
}
