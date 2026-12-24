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

/** Written static_cast target and operand; syntax alone proves no conversion. */
public final class StaticCast implements Expression {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;
    private final CppTypeId target;
    private final Expression operand;
    private final List<Node> targetNodes;
    private final List<Node> operandNodes;

    public StaticCast(final Fragment fragment, final CppTypeId target, final Expression operand) {
        this.fragment = fragment;
        this.target = Objects.requireNonNull(target, "target");
        this.operand = Objects.requireNonNull(operand, "operand");
        this.targetNodes = List.of(target);
        this.operandNodes = List.of(operand);
    }

    public CppTypeId target() { return target; }
    public Expression operand() { return operand; }
    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        if (Identifiers.CPP_TYPE_ID.equals(tag)) return targetNodes;
        if (Identifiers.OPERAND.equals(tag)) return operandNodes;
        return List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(CppTypeId.TYPE, Identifiers.CPP_TYPE_ID)
            .required(ExpressionType.INSTANCE, Identifiers.OPERAND).create();

        @Override public String name() { return Identifiers.CPP_STATIC_CAST; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }

        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private CppTypeId target;
                private Expression operand;

                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (nodes.size() != 1) return false;
                    if (Identifiers.CPP_TYPE_ID.equals(tag) && nodes.getFirst() instanceof CppTypeId typeId) {
                        target = typeId;
                        return true;
                    }
                    if (Identifiers.OPERAND.equals(tag) && nodes.getFirst() instanceof Expression value) {
                        operand = value;
                        return true;
                    }
                    return false;
                }
                @Override public boolean valid() { return target != null && operand != null; }
                @Override public Node create() { return new StaticCast(fragment, target, operand); }
            };
        }
    }
}
