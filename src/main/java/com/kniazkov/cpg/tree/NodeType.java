/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Collections;
import java.util.Set;

/**
 * The root type of the type hierarchy.
 */
public final class NodeType implements AbstractType {

    /**
     * The singleton instance.
     */
    public static final NodeType INSTANCE = new NodeType();

    private static final Set<AbstractType> PARENTS = Collections.emptySet();

    private NodeType() {
    }

    @Override
    public String name() {
        return "node";
    }

    @Override
    public Set<AbstractType> parents() {
        return PARENTS;
    }
}
