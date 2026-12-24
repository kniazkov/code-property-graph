/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.math.BigInteger;
import java.util.List;

/** Immutable ordered nonnegative execution codes of a decoded literal. */
public record CharacterCodes(List<BigInteger> values) {
    public CharacterCodes {
        values = List.copyOf(values);
        if (values.isEmpty() || values.stream().anyMatch(code -> code.signum() < 0)) {
            throw new IllegalArgumentException("Character execution codes must be nonempty and nonnegative");
        }
    }
    static boolean hasNonScalar(final List<BigInteger> values) {
        return values.stream().anyMatch(code -> code.compareTo(BigInteger.valueOf(0x10ffff)) > 0
            || code.compareTo(BigInteger.valueOf(0xd800)) >= 0 && code.compareTo(BigInteger.valueOf(0xdfff)) <= 0);
    }
}
