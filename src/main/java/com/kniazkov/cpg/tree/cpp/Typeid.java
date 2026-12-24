/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Written C++ typeid with exactly one type-id or expression operand; RTTI is not modeled. */
public final class Typeid implements Expression {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;
    private final List<Node> expressionNodes;
    private final List<Node> typeNodes;

    public Typeid(final Fragment fragment, final Expression expression, final CppTypeId typeId) {
        if ((expression == null) == (typeId == null)) {
            throw new IllegalArgumentException("typeid requires exactly one type-id or expression");
        }
        this.fragment = fragment;
        this.expressionNodes = expression == null ? List.of() : List.of(expression);
        this.typeNodes = typeId == null ? List.of() : List.of(typeId);
    }

    public Optional<Expression> expression() {
        return expressionNodes.isEmpty() ? Optional.empty() : Optional.of((Expression) expressionNodes.getFirst());
    }
    public Optional<CppTypeId> typeId() {
        return typeNodes.isEmpty() ? Optional.empty() : Optional.of((CppTypeId) typeNodes.getFirst());
    }
    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.OPERAND -> expressionNodes;
            case Identifiers.CPP_TYPE_ID -> typeNodes;
            default -> List.of();
        };
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .optional(ExpressionType.INSTANCE, Identifiers.OPERAND)
            .optional(CppTypeId.TYPE, Identifiers.CPP_TYPE_ID).create();

        @Override public String name() { return Identifiers.CPP_TYPEID; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Expression expression;
                private CppTypeId typeId;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (Identifiers.OPERAND.equals(tag)) {
                        if (nodes.isEmpty()) {
                            expression = null;
                            return true;
                        }
                        if (typeId != null || nodes.size() != 1 || !(nodes.getFirst() instanceof Expression operand)) {
                            return false;
                        }
                        expression = operand;
                        return true;
                    }
                    if (!Identifiers.CPP_TYPE_ID.equals(tag)) {
                        return false;
                    }
                    if (nodes.isEmpty()) {
                        typeId = null;
                        return true;
                    }
                    if (expression != null || nodes.size() != 1 || !(nodes.getFirst() instanceof CppTypeId operand)) {
                        return false;
                    }
                    typeId = operand;
                    return true;
                }
                @Override public boolean valid() { return (expression != null) != (typeId != null); }
                @Override public Node create() { return new Typeid(fragment, expression, typeId); }
            };
        }
    }
}
