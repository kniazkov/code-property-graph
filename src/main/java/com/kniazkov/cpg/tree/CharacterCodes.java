/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.math.BigInteger;
import java.util.List;

/** Immutable ordered execution codes of one decoded character literal. */
public record CharacterCodes(List<BigInteger> values) {
    public CharacterCodes {
        values = List.copyOf(values);
        if (values.isEmpty() || values.stream().anyMatch(code -> code.signum() < 0)) {
            throw new IllegalArgumentException("Character execution codes must be nonempty and nonnegative");
        }
    }
}
