/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

/**
 * A directed relation produced by analysis, separate from the syntax tree's child roles.
 */
public enum Relation {

    /**
     * A scope declares an entity directly in that scope (for example, a declarator).
     */
    DECLARES,

    /**
     * A name use refers to the declaration resolved by name lookup.
     */
    REFERS_TO,

    /**
     * A call site refers to the resolved callable declaration.
     */
    CALLS,

    /**
     * A node refers to its computed type.
     */
    HAS_TYPE,

    /**
     * A problematic node refers to a separate diagnostic, not a syntax child.
     */
    HAS_DIAGNOSTIC,

    /** A construction opens this lexical scope. */
    HAS_SCOPE,

    /** A lexical scope is immediately enclosed by another scope. */
    PARENT_SCOPE
}
