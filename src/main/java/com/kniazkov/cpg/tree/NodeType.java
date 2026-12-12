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

    private NodeType() {
    }

    @Override
    public String name() {
        return Identifiers.NODE;
    }

    @Override
    public Set<AbstractType> parents() {
        return Collections.emptySet();
    }
}
