/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.analysis.CppIntegralType;
import java.math.BigInteger;
import java.util.List;

/** The explicit ordinary-language execution policy for C++03 character literals. */
final class CppCharacterValue {
    private CppCharacterValue() {
    }

    record Result(BigInteger value, List<BigInteger> codes) {
    }

    static Result decode(final String decoded, final boolean wide, final CppTargetDataModel model) {
        // Numeric escapes were already checked against the primary encoding by the token decoder.
        // Only extended source characters (direct phase-one equivalents or UCNs) can reach fallback.
        final var codes = decoded.codePoints().mapToObj(point -> model.characterProfile().characterCode(point, wide)).toList();
        if (codes.isEmpty()) {
            throw new IllegalArgumentException("Empty character literal");
        }
        final CppIntegralType type = wide ? CppIntegralType.WCHAR_T
            : codes.size() == 1 ? CppIntegralType.CHAR : CppIntegralType.INT;
        final var layout = type.layout(model).orElseThrow();
        BigInteger value = BigInteger.ZERO;
        for (final BigInteger code : codes) {
            // The explicit implementation-defined wide multicharacter value is the final code.
            // The narrow multicharacter value packs left-to-right in target character-width slots.
            value = wide ? code : value.shiftLeft(model.charBits()).or(code);
            if (value.bitLength() > layout.bits()) {
                value = value.mod(BigInteger.ONE.shiftLeft(layout.bits()));
            }
        }
        // Interpret the retained target representation as a signed value only for signed layouts.
        if (layout.signedness() == CppIntegralType.Signedness.SIGNED && value.testBit(layout.bits() - 1)) {
            value = value.subtract(BigInteger.ONE.shiftLeft(layout.bits()));
        }
        return new Result(value, codes);
    }
}
