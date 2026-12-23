/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.analysis.CppIntegralType;
import java.math.BigInteger;

/** The explicit ordinary-language execution policy for C++03 character literals. */
final class CppCharacterValue {
    private CppCharacterValue() {
    }

    static BigInteger decode(final String decoded, final boolean wide, final CppTargetDataModel model) {
        final var codes = model.characterProfile().codes(decoded, wide);
        if (codes.isEmpty()) {
            throw new IllegalArgumentException("Empty character literal");
        }
        final CppIntegralType type = wide ? CppIntegralType.WCHAR_T
            : codes.size() == 1 ? CppIntegralType.CHAR : CppIntegralType.INT;
        final var layout = type.layout(model).orElseThrow();
        BigInteger value = BigInteger.ZERO;
        for (final int code : codes) {
            // The explicit implementation-defined wide multicharacter value is the final code.
            // The narrow multicharacter value packs left-to-right in target character-width slots.
            value = wide ? BigInteger.valueOf(code) : value.shiftLeft(model.charBits()).or(BigInteger.valueOf(code));
            if (value.bitLength() > layout.bits()) {
                value = value.mod(BigInteger.ONE.shiftLeft(layout.bits()));
            }
        }
        // Interpret the retained target representation as a signed value only for signed layouts.
        return layout.signedness() == CppIntegralType.Signedness.SIGNED && value.testBit(layout.bits() - 1)
            ? value.subtract(BigInteger.ONE.shiftLeft(layout.bits())) : value;
    }
}
