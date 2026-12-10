/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/**
 * The cardinality of a child node.
 */
public enum Cardinality {

    /**
     * Exactly one required child node.
     */
    REQUIRED,

    /**
     * Zero or one optional child node.
     */
    OPTIONAL,

    /**
     * A list of child nodes, zero or more.
     */
    LIST
}
