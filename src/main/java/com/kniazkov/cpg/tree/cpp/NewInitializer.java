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
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Written new-initializer parentheses and arguments, without constructor selection. */
public final class NewInitializer implements Node {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;
    private final List<Expression> arguments;
    private final List<Node> argumentNodes;

    public NewInitializer(final Fragment fragment, final List<? extends Expression> arguments) {
        this.fragment = fragment;
        this.arguments = List.copyOf(arguments);
        this.argumentNodes = List.copyOf(arguments);
    }

    public List<Expression> arguments() { return arguments; }
    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        return Identifiers.ARGUMENT.equals(tag) ? argumentNodes : List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(ExpressionType.INSTANCE, Identifiers.ARGUMENT).create();
        @Override public String name() { return Identifiers.CPP_NEW_INITIALIZER; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private List<Expression> arguments = List.of();
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (!Identifiers.ARGUMENT.equals(tag) || nodes.stream().anyMatch(node -> !(node instanceof Expression))) {
                        return false;
                    }
                    arguments = nodes.stream().map(Expression.class::cast).toList();
                    return true;
                }
                @Override public boolean valid() { return true; }
                @Override public Node create() { return new NewInitializer(fragment, arguments); }
            };
        }
    }
}
