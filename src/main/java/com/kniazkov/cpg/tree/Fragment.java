/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Objects;

/**
 * A fragment of source code.
 *
 * <p>This is an immutable value object. The fragment covers the range from
 * {@code begin} (inclusive) to {@code end} (exclusive).</p>
 *
 * @param source the source of the code
 * @param begin  the first position, inclusive
 * @param end    the last position, exclusive
 */
public record Fragment(Source source, Position begin, Position end) {

    /**
     * A fragment that represents a non-existent source fragment.
     *
     * <p>Its source always returns an empty string, and both positions are
     * {@code (1, 1, 0)}.</p>
     */
    public static final Fragment EMPTY = new Fragment(
        new MetadataSource(""),
        new Position(1, 1, 0),
        new Position(1, 1, 0)
    );

    /**
     * Creates a fragment, rejecting {@code null} components and reversed offsets.
     *
     * @param source the source of the code
     * @param begin  the first position, inclusive
     * @param end    the last position, exclusive
     */
    public Fragment {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(begin, "begin");
        Objects.requireNonNull(end, "end");
        if (begin.offset() > end.offset()) {
            throw new IllegalArgumentException("begin offset must not exceed end offset");
        }
    }
}
