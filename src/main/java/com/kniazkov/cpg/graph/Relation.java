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
     * A lexical scope declares one syntax occurrence directly in that scope.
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
    PARENT_SCOPE,

    /** A pointer type points at its canonical element type. */
    TYPE_ELEMENT,

    /** A class type points at the declaration that identifies it. */
    TYPE_DECLARATION,

    /** An application site points to the conversion used there. */
    HAS_CONVERSION,

    /** An implicit conversion points to the unchanged source expression. */
    CONVERSION_SOURCE,

    /** Callable definition to its detached entry; not a control-flow transition. */
    HAS_ENTRY,

    /** Callable definition to its detached normal exit; not a control-flow transition. */
    HAS_EXIT,

    /** Guaranteed intraprocedural control-flow transition. */
    CFG_NEXT,

    /** Unordered evaluation group to a required member's entry; not sequencing. */
    CFG_EVALUATES,

    /** Control continues here when the evaluated predicate is true. */
    CFG_TRUE,

    /** Control continues here when the evaluated predicate is false. */
    CFG_FALSE
}
