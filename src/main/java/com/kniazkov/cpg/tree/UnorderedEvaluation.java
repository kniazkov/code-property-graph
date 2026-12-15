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

/** An evaluation that requires all of its members, without fixing their order. */
public final class UnorderedEvaluation implements Node {

    /** The shared descriptor for this detached control-flow node. */
    public static final Type TYPE = new UnorderedEvaluationType();

    private final Fragment fragment;

    /** Creates a detached control-flow node with an optional location. */
    public UnorderedEvaluation(final Fragment fragment) {
        this.fragment = fragment;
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
        return List.of();
    }

    private static final class UnorderedEvaluationType implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

        @Override
        public String name() {
            return Identifiers.UNORDERED_EVALUATION;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Set.of();
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private Fragment fragment;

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
                    return false;
                }

                @Override
                public boolean valid() {
                    return true;
                }

                @Override
                public Node create() {
                    return new UnorderedEvaluation(fragment);
                }
            };
        }
    }
}
