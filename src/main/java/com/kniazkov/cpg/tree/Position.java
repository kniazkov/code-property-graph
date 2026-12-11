/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/**
 * A position in the source code.
 *
 * <p>This is an immutable value object.</p>
 *
 * @param line   the line number, starting at 1
 * @param column the column in UTF-16 code units, starting at 1
 * @param offset the absolute offset in UTF-16 code units, starting at 0
 */
public record Position(int line, int column, int offset) {

    /**
     * Creates a position, validating the coordinate ranges.
     *
     * @param line   the line number, starting at 1
     * @param column the column in UTF-16 code units, starting at 1
     * @param offset the absolute offset in UTF-16 code units, starting at 0
     */
    public Position {
        if (line < 1) {
            throw new IllegalArgumentException("line must be >= 1");
        }
        if (column < 1) {
            throw new IllegalArgumentException("column must be >= 1");
        }
        if (offset < 0) {
            throw new IllegalArgumentException("offset must be >= 0");
        }
    }
}
