/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** Access levels that can be explicitly written in source. */
public enum AccessVisibility {
    PRIVATE("private"), PROTECTED("protected"), PUBLIC("public");

    private final String spelling;

    AccessVisibility(final String spelling) {
        this.spelling = spelling;
    }

    /** Returns the stable spelling stored in the visibility property. */
    public String spelling() {
        return spelling;
    }
}
