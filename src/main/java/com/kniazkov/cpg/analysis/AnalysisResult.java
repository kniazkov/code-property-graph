/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

/**
 * A result category that can be requested through the parser configuration.
 * Categories are not internal pass outputs: one category may need several scoped products.
 */
public enum AnalysisResult {
    /** Analysis diagnostics. */
    DIAGNOSTICS,
    /** Scopes and their declarations. */
    SCOPES,
    /** Resolved name references. */
    REFERS_TO,
    /** Computed types. */
    HAS_TYPE,
    /** Ordinary called-name lookup, independent of argument types and overload selection. */
    CALL_LOOKUP,
    /** Resolved call targets. */
    CALLS,
    /** Control flow graph. */
    CFG,
    /** Data flow graph. */
    DFG,
    /** Direct declarations in each lexical scope and their points of declaration. */
    DECLARATIONS,
    /** Compatible declaration occurrences and their proved same-region semantic identities. */
    DECLARATION_ENTITIES,
    /** Availability of written defaults at function declaration points, not invocation substitution. */
    DEFAULT_ARGUMENTS,
    /** Constant values for supported integer expressions and Boolean or floating literals. */
    CONSTANTS
}
