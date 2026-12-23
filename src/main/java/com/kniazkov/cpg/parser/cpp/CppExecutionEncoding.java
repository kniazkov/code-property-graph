/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

/**
 * Host-independent execution character mappings supported by the project profiles.
 * Each accepted Unicode scalar maps to one code of the same numeric value.
 */
public enum CppExecutionEncoding {
    ASCII(0x7f),
    LATIN1(0xff),
    UNICODE_BMP(0xffff),
    UNICODE_SCALAR(0x10ffff);

    private final int maximumCode;

    CppExecutionEncoding(final int maximumCode) {
        this.maximumCode = maximumCode;
    }

    /** Maximum code in this mapping, not the integer storage maximum. */
    public int maximumCode() {
        return maximumCode;
    }

    /** Surrogate code points are not characters, even in the BMP profile. */
    public boolean supports(final int codePoint) {
        return codePoint >= 0 && codePoint <= maximumCode && (codePoint < 0xd800 || codePoint > 0xdfff);
    }

    /** Returns one execution code or rejects a character outside this profile. */
    public int code(final int codePoint) {
        if (!supports(codePoint)) {
            throw new IllegalArgumentException("Character not representable in execution encoding " + name());
        }
        return codePoint;
    }
}
