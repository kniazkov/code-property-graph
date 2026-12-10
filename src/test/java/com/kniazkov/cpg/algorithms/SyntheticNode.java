/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Type;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A synthetic node that is deliberately not an expression.
 *
 * <p>It is used to check that replacing an expression with an incompatible
 * node is rejected by the tree assembler.</p>
 */
final class SyntheticNode implements Node {

    private final Fragment fragment;

    SyntheticNode(final Fragment fragment) {
        this.fragment = Objects.requireNonNull(fragment, "fragment");
    }

    @Override
    public Type type() {
        return SyntheticType.INSTANCE;
    }

    @Override
    public Fragment fragment() {
        return fragment;
    }

    @Override
    public Map<String, String> properties() {
        return Collections.emptyMap();
    }

    @Override
    public List<Node> children(final String tag) {
        return Collections.emptyList();
    }

    /**
     * The type of the synthetic node.
     */
    private static final class SyntheticType implements Type {

        static final SyntheticType INSTANCE = new SyntheticType();

        @Override
        public String name() {
            return "synthetic";
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Collections.emptySet();
        }

        @Override
        public Builder builder() {
            throw new UnsupportedOperationException("Synthetic nodes cannot be built");
        }
    }
}
