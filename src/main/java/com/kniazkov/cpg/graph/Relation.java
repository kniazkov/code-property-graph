/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

/**
 * The type of a relation (edge) between two nodes of the graph.
 *
 * <p>These are anticipated relation kinds; the set may grow as more language
 * constructs are supported.</p>
 */
public enum Relation {

    /**
     * A declaration declares one of its declarators.
     */
    DECLARES,

    /**
     * A variable usage refers to the declaration it resolves to.
     */
    REFERS_TO,

    /**
     * A declarator is initialized by an expression.
     */
    INITIALIZES,

    /**
     * A call refers to the declaration of the called function.
     */
    CALLS,

    /**
     * A node has a type.
     */
    HAS_TYPE,

    /**
     * A function or block has a body statement.
     */
    BODY,

    /**
     * A control statement has a condition expression.
     */
    CONDITION,

    /**
     * A return statement returns an expression.
     */
    RETURNS
}
