/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;

/** Immutable ordered arguments associated with a syntax error code. */
public record ErrorParameters(List<String> values) {

    public ErrorParameters {
        values = List.copyOf(values);
    }
}
