/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import java.math.BigInteger;
import java.util.List;

/** Immutable unterminated code units of one constituent string token; an empty sequence is exact evidence. */
public record StringPartCodes(List<BigInteger> values) {
    public StringPartCodes {
        values = List.copyOf(values);
        if (values.stream().anyMatch(code -> code.signum() < 0)) {
            throw new IllegalArgumentException("String part code units must be nonnegative");
        }
    }

}
