/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.StatementType;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Represents two C++ statement parses of one source range, before name lookup. */
public final class AmbiguousStatement implements Statement, AlternativeNode {

    /** The C++-specific syntax type of this node. */
    public static final Type TYPE = new AmbiguousStatementType();

    private final Fragment fragment;
    private final Declaration declaration;
    private final ExpressionStatement expression;
    private final List<Node> declarationChild;
    private final List<Node> expressionChild;
    private final List<Statement> alternatives;

    /** Creates an unresolved occurrence from independently parsed alternatives. */
    public AmbiguousStatement(final Fragment fragment, final Declaration declaration,
                              final ExpressionStatement expression) {
        this.fragment = fragment;
        this.declaration = declaration;
        this.expression = expression;
        this.declarationChild = List.of(declaration);
        this.expressionChild = List.of(expression);
        this.alternatives = List.of(declaration, expression);
    }

    /** Returns the declaration alternative. */
    public Declaration declaration() {
        return declaration;
    }

    /** Returns the expression-statement alternative. */
    public ExpressionStatement expression() {
        return expression;
    }

    /** Returns both alternatives, declaration first. */
    @Override
    public List<Statement> alternatives() {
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
        if (Identifiers.EXPRESSION_STATEMENT.equals(tag)) {
            return expressionChild;
        }
        return List.of();
    }

    private static final class AmbiguousStatementType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(Declaration.TYPE, Identifiers.DECLARATION)
            .required(ExpressionStatement.TYPE, Identifiers.EXPRESSION_STATEMENT)
            .create();
        private static final Set<AbstractType> PARENTS = Set.of(StatementType.INSTANCE);

        @Override
        public String name() {
            return Identifiers.CPP_AMBIGUOUS_STATEMENT;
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
                private ExpressionStatement expression;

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
                    } else if (Identifiers.EXPRESSION_STATEMENT.equals(tag) && child instanceof ExpressionStatement candidate) {
                        expression = candidate;
                    } else {
                        return false;
                    }
                    return true;
                }

                @Override
                public boolean valid() {
                    return declaration != null && expression != null;
                }

                @Override
                public Node create() {
                    if (!valid()) {
                        throw new IllegalStateException("An ambiguous statement requires both alternatives");
                    }
                    return new AmbiguousStatement(fragment, declaration, expression);
                }
            };
        }
    }
}
