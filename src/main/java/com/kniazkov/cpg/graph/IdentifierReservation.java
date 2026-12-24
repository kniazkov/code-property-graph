/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

/** C++03 implementation-reservation category known from spelling and declaration context. */
public enum IdentifierReservation {

    /** No spelling-based reservation in this context; library-name reservation may still apply. */
    NOT_RESERVED_BY_SPELLING,

    /** Double underscore anywhere, or initial underscore followed by an uppercase ASCII letter. */
    RESERVED_FOR_ANY_USE,

    /** Initial underscore in a declaration belonging to the global namespace. */
    RESERVED_IN_GLOBAL_NAMESPACE;

    public boolean isReserved() {
        return this != NOT_RESERVED_BY_SPELLING;
    }
}
