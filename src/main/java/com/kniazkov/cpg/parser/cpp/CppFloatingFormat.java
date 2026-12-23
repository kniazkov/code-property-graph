/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

/** Explicit binary numerical formats, including subnormals; not storage sizes or host formats. */
public enum CppFloatingFormat {
    BINARY32(24, -126, 127),
    BINARY64(53, -1022, 1023),
    BINARY80(64, -16382, 16383),
    BINARY128(113, -16382, 16383),
    UNKNOWN(0, 0, 0);

    private final int precision;
    private final int minimumExponent;
    private final int maximumExponent;

    CppFloatingFormat(final int precision, final int minimumExponent, final int maximumExponent) {
        this.precision = precision;
        this.minimumExponent = minimumExponent;
        this.maximumExponent = maximumExponent;
    }

    public boolean known() { return this != UNKNOWN; }
    public int precision() { return precision; }
    public int minimumExponent() { return minimumExponent; }
    public int maximumExponent() { return maximumExponent; }

    /** Exponent of the smallest positive subnormal. */
    public int minimumScale() { return minimumExponent - precision + 1; }

    /** Exponent of the integer significand at the largest finite value. */
    public int maximumScale() { return maximumExponent - precision + 1; }

    /** A known wider language format must contain the narrower format's numeric values. */
    boolean contains(final CppFloatingFormat narrower) {
        return !known() || !narrower.known() || precision >= narrower.precision
            && minimumExponent <= narrower.minimumExponent && maximumExponent >= narrower.maximumExponent;
    }
}
