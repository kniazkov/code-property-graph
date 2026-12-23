/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.analysis.CppIntegralType;
import java.util.List;
import java.util.Objects;

/** Ordinary-language execution character sets and the underlying integer of wchar_t. */
public record CppCharacterProfile(CppExecutionEncoding narrow, CppExecutionEncoding wide,
                                  CppIntegralType wideUnderlying) {

    /** An explicit 16-bit wchar_t profile for conventional 16-bit short targets. */
    public static final CppCharacterProfile LATIN1_WCHAR16 = new CppCharacterProfile(
        CppExecutionEncoding.LATIN1, CppExecutionEncoding.UNICODE_BMP, CppIntegralType.UNSIGNED_SHORT);

    /** An explicit 32-bit wchar_t profile for conventional 32-bit int targets. */
    public static final CppCharacterProfile LATIN1_WCHAR32 = new CppCharacterProfile(
        CppExecutionEncoding.LATIN1, CppExecutionEncoding.UNICODE_SCALAR, CppIntegralType.INT);

    public CppCharacterProfile {
        Objects.requireNonNull(narrow, "narrow");
        Objects.requireNonNull(wide, "wide");
        Objects.requireNonNull(wideUnderlying, "wideUnderlying");
        if (narrow != CppExecutionEncoding.ASCII && narrow != CppExecutionEncoding.LATIN1
            || wide != CppExecutionEncoding.UNICODE_BMP && wide != CppExecutionEncoding.UNICODE_SCALAR
            || wideUnderlying.rank().isEmpty()) {
            throw new IllegalArgumentException("Invalid C++ execution character profile");
        }
    }

    /** The historical-compatible project default, regardless of JVM/host locale. */
    static CppCharacterProfile defaultForIntWidth(final int intBits) {
        // The signed underlying type must hold every Unicode scalar, not just UTF-16 code units.
        return intBits >= 22 ? LATIN1_WCHAR32 : new CppCharacterProfile(
            CppExecutionEncoding.LATIN1, CppExecutionEncoding.UNICODE_SCALAR, CppIntegralType.LONG);
    }

    /** Maps decoded Unicode text to execution codes without changing the syntax or decoding escapes twice. */
    public List<Integer> codes(final String decoded, final boolean wideText) {
        final var encoding = wideText ? wide : narrow;
        return decoded.codePoints().map(encoding::code).boxed().toList();
    }

    /** Returns a profile with a different narrow encoding, retaining the wide representation. */
    public CppCharacterProfile withNarrow(final CppExecutionEncoding encoding) {
        return new CppCharacterProfile(encoding, wide, wideUnderlying);
    }
}
