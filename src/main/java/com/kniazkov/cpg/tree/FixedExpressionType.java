/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;

/** Shared descriptor and builder for fixed-arity expressions. */
final class FixedExpressionType implements Type {

    private static final List<String> BINARY_ROLES = List.of(Identifiers.LEFT, Identifiers.RIGHT);
    private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);

    private final String name;
    private final List<String> roles;
    private final Set<ChildDescriptor> children;
    private final BiFunction<Fragment, Expression[], Expression> factory;

    private FixedExpressionType(final String name, final List<String> roles,
                                final BiFunction<Fragment, Expression[], Expression> factory) {
        this.name = name;
        this.roles = roles;
        this.factory = factory;
        final var descriptors = ChildDescriptor.builder();
        for (final String role : roles) {
            descriptors.required(ExpressionType.INSTANCE, role);
        }
        this.children = descriptors.create();
    }

    static Type binary(final String name, final BinaryFactory factory) {
        return new FixedExpressionType(name, BINARY_ROLES,
            (fragment, operands) -> factory.create(fragment, operands[0], operands[1]));
    }

    static Type single(final String name, final String role,
                       final BiFunction<Fragment, Expression, Expression> factory) {
        return new FixedExpressionType(name, List.of(role),
            (fragment, operands) -> factory.apply(fragment, operands[0]));
    }

    static Type ternary(final String name, final String first, final String second, final String third,
                        final TernaryFactory factory) {
        return new FixedExpressionType(name, List.of(first, second, third),
            (fragment, operands) -> factory.create(fragment, operands[0], operands[1], operands[2]));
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
            private final Expression[] operands = new Expression[roles.size()];
            private Fragment fragment;

            @Override
            public void setFragment(final Fragment fragment) {
                this.fragment = Objects.requireNonNull(fragment, "fragment");
            }

            @Override
            public <T> boolean setProperty(final Property<T> key, final T value) {
                return false;
            }

            @Override
            public boolean setChildren(final String tag, final List<Node> nodes) {
                final int index = tag == null ? -1 : roles.indexOf(tag);
                if (index < 0 || nodes.size() != 1 || !(nodes.getFirst() instanceof Expression child)) {
                    return false;
                }
                // Assign by role, not visitation order: deserialization can visit either operand first.
                operands[index] = child;
                return true;
            }

            @Override
            public boolean valid() {
                for (final Expression operand : operands) {
                    if (operand == null) {
                        return false;
                    }
                }
                return true;
            }

            @Override
            public Node create() {
                if (!valid()) {
                    throw new IllegalStateException(name + " requires all expression children");
                }
                return factory.apply(fragment, operands);
            }
        };
    }

    @FunctionalInterface
    interface BinaryFactory {

        Expression create(Fragment fragment, Expression left, Expression right);
    }

    @FunctionalInterface
    interface TernaryFactory {

        Expression create(Fragment fragment, Expression first, Expression second, Expression third);
    }
}
