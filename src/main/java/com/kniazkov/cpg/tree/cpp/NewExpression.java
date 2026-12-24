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

/** Explicit parenthesized new type-id; allocation and result semantics are not modeled. */
public final class NewExpression implements Expression {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;
    private final CppTypeId target;
    private final List<Node> targetNodes;
    private final List<Node> initializerNodes;

    public NewExpression(final Fragment fragment, final CppTypeId target, final NewInitializer initializer) {
        this.fragment = fragment;
        this.target = Objects.requireNonNull(target, "target");
        this.targetNodes = List.of(target);
        this.initializerNodes = initializer == null ? List.of() : List.of(initializer);
    }

    public CppTypeId target() { return target; }

    /** Distinguishes absent initialization from written empty parentheses. */
    public Optional<NewInitializer> initializer() {
        return initializerNodes.isEmpty() ? Optional.empty() : Optional.of((NewInitializer) initializerNodes.getFirst());
    }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.CPP_TYPE_ID -> targetNodes;
            case Identifiers.INITIALIZER -> initializerNodes;
            default -> List.of();
        };
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(CppTypeId.TYPE, Identifiers.CPP_TYPE_ID)
            .optional(NewInitializer.TYPE, Identifiers.INITIALIZER).create();
        @Override public String name() { return Identifiers.CPP_NEW_EXPRESSION; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private CppTypeId target;
                private NewInitializer initializer;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (Identifiers.CPP_TYPE_ID.equals(tag) && nodes.size() == 1 && nodes.getFirst() instanceof CppTypeId value) {
                        target = value;
                        return true;
                    }
                    if (Identifiers.INITIALIZER.equals(tag)) {
                        if (nodes.isEmpty()) {
                            initializer = null;
                            return true;
                        }
                        if (nodes.size() == 1 && nodes.getFirst() instanceof NewInitializer value) {
                            initializer = value;
                            return true;
                        }
                    }
                    return false;
                }
                @Override public boolean valid() { return target != null; }
                @Override public Node create() { return new NewExpression(fragment, target, initializer); }
            };
        }
    }
}
