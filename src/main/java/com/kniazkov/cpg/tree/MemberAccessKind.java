/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** The written syntax of a member selection. */
public enum MemberAccessKind {

    DOT("."),
    ARROW("->");

    private final String spelling;

    MemberAccessKind(final String spelling) {
        this.spelling = spelling;
    }

    /** Returns the stable source and JSON spelling. */
    public String spelling() {
        return spelling;
    }

    static MemberAccessKind forSpelling(final String spelling) {
        return switch (spelling) {
            case "." -> DOT;
            case "->" -> ARROW;
            default -> null;
        };
    }
}
