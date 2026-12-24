/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Shared descriptor and builder for control statements with named fixed-arity children. */
final class ControlStatementType implements Type {

    private static final Set<AbstractType> PARENTS = Set.of(StatementType.INSTANCE);

    private final String name;
    private final Set<ChildDescriptor> children;
    private final Factory factory;
    private final List<Role> roles;
    private final Predicate<Node[]> validShape;

    ControlStatementType(final String name, final Factory factory, final Role... roles) {
        this(name, factory, nodes -> true, roles);
    }

    ControlStatementType(final String name, final Factory factory, final Predicate<Node[]> validShape, final Role... roles) {
        this.name = name;
        this.validShape = validShape;
        this.factory = factory;
        this.roles = List.of(roles);
        final var builder = ChildDescriptor.builder();
        for (final Role role : roles) {
            if (role.optional()) {
                builder.optional(role.type(), role.tag());
            } else {
                builder.required(role.type(), role.tag());
            }
        }
        this.children = builder.create();
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public Set<ChildDescriptor> children() {
        return children;
    }

    @Override
    public Set<AbstractType> parents() {
        return PARENTS;
    }

    @Override
    public Builder builder() {
        return new Builder() {
            private Fragment fragment;
            private final Node[] nodes = new Node[roles.size()];

            @Override
            public void setFragment(final Fragment value) {
                fragment = Objects.requireNonNull(value, "fragment");
            }

            @Override
            public <T> boolean setProperty(final Property<T> key, final T value) {
                return false;
            }

            @Override
            public boolean setChildren(final String tag, final List<Node> values) {
                for (int index = 0; index < roles.size(); index++) {
                    final Role role = roles.get(index);
                    if (!role.tag().equals(tag)) {
                        continue;
                    }
                    if (role.optional() && values.isEmpty()) {
                        nodes[index] = null;
                        return true;
                    }
                    if (values.size() != 1 || !role.valueClass().isInstance(values.getFirst())) {
                        return false;
                    }
                    // Build by role rather than visit order so JSON objects can reorder children.
                    nodes[index] = values.getFirst();
                    return true;
                }
                return false;
            }

            @Override
            public boolean valid() {
                for (int index = 0; index < roles.size(); index++) {
                    if (!roles.get(index).optional() && nodes[index] == null) {
                        return false;
                    }
                }
                return validShape.test(nodes);
            }

            @Override
            public Node create() {
                if (!valid()) {
                    throw new IllegalStateException("Missing required child of " + name);
                }
                return factory.create(fragment, nodes);
            }
        };
    }

    @FunctionalInterface
    interface Factory {

        Statement create(Fragment fragment, Node[] nodes);
    }

    record Role(String tag, AbstractType type, Class<? extends Node> valueClass, boolean optional) {

        static Role expression(final String tag, final boolean optional) {
            return new Role(tag, ExpressionType.INSTANCE, Expression.class, optional);
        }

        static Role declaration(final String tag, final boolean optional) {
            return new Role(tag, Declaration.TYPE, Declaration.class, optional);
        }

        static Role conditionAmbiguity(final String tag) {
            return new Role(tag, AmbiguousCondition.TYPE, AmbiguousCondition.class, true);
        }

        static Role statement(final String tag, final boolean optional) {
            return new Role(tag, StatementType.INSTANCE, Statement.class, optional);
        }
    }
}
