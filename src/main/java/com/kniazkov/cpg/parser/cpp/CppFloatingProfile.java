/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.FloatingLiteral.Precision;
import java.util.Objects;

/** Immutable numerical formats for the three distinct C++03 floating arithmetic types. */
public record CppFloatingProfile(CppFloatingFormat floatFormat, CppFloatingFormat doubleFormat,
                                 CppFloatingFormat longDoubleFormat) {
    /** Deliberately fixed on every host and independent of pointer and integer widths. */
    public static final CppFloatingProfile DEFAULT = new CppFloatingProfile(
        CppFloatingFormat.BINARY32, CppFloatingFormat.BINARY64, CppFloatingFormat.BINARY80);

    public CppFloatingProfile {
        Objects.requireNonNull(floatFormat, "float format");
        Objects.requireNonNull(doubleFormat, "double format");
        Objects.requireNonNull(longDoubleFormat, "long double format");
        if (!doubleFormat.contains(floatFormat) || !longDoubleFormat.contains(doubleFormat)
            || !longDoubleFormat.contains(floatFormat)) {
            throw new IllegalArgumentException("Inconsistent C++ floating format hierarchy");
        }
    }

    public CppFloatingFormat format(final Precision precision) {
        return switch (precision) {
            case FLOAT -> floatFormat;
            case DOUBLE -> doubleFormat;
            case LONG_DOUBLE -> longDoubleFormat;
        };
    }
}
