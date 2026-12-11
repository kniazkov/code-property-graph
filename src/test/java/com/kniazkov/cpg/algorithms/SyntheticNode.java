/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Type;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A synthetic node that is deliberately not an expression.
 *
 * <p>It is used to check that replacing an expression with an incompatible
 * node is rejected by the tree assembler.</p>
 */
final class SyntheticNode implements Node {

    private static final Map<String, String> NO_PROPERTIES = Collections.emptyMap();
    private static final List<Node> NO_CHILDREN = Collections.emptyList();

    private final Optional<Fragment> fragment;

    SyntheticNode(final Optional<Fragment> fragment) {
        this.fragment = Objects.requireNonNull(fragment, "fragment");
    }

    @Override
    public Type type() {
        return SyntheticType.INSTANCE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return fragment;
    }

    @Override
    public Map<String, String> properties() {
        return NO_PROPERTIES;
    }

    @Override
    public List<Node> children(final String tag) {
        return NO_CHILDREN;
    }

    /**
     * The type of the synthetic node.
     */
    private static final class SyntheticType implements Type {

        static final SyntheticType INSTANCE = new SyntheticType();

        private static final Set<ChildDescriptor> CHILDREN = Collections.emptySet();
        private static final Set<AbstractType> PARENTS = Collections.emptySet();

        @Override
        public String name() {
            return "synthetic";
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
            throw new UnsupportedOperationException("Synthetic nodes cannot be built");
        }
    }
}
