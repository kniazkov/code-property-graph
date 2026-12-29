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

/** One direct-declarator array suffix; omission of the bound is written syntax, not a failed expression. */
public final class ArraySpecifier implements DeclaratorSuffix {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;
    private final List<Node> boundNodes;

    public ArraySpecifier(final Fragment fragment, final Expression bound) {
        this.fragment = fragment;
        this.boundNodes = bound == null ? List.of() : List.of(bound);
    }

    public Optional<Expression> bound() {
        return boundNodes.isEmpty() ? Optional.empty() : Optional.of((Expression) boundNodes.getFirst());
    }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        return Identifiers.ARRAY_BOUND_EXPRESSION.equals(tag) ? boundNodes : List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(DeclaratorSuffixType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .optional(ExpressionType.INSTANCE, Identifiers.ARRAY_BOUND_EXPRESSION).create();
        @Override public String name() { return Identifiers.ARRAY_SPECIFIER; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Expression bound;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (!Identifiers.ARRAY_BOUND_EXPRESSION.equals(tag)) {
                        return false;
                    }
                    if (nodes.isEmpty()) {
                        bound = null;
                        return true;
                    }
                    if (nodes.size() != 1 || !(nodes.getFirst() instanceof Expression expression)) {
                        return false;
                    }
                    bound = expression;
                    return true;
                }
                @Override public boolean valid() { return true; }
                @Override public Node create() { return new ArraySpecifier(fragment, bound); }
            };
        }
    }
}
