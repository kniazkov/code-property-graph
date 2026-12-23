/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

/**
 * Immutable C++03 ordinary-language integer and pointer widths, in bits.
 * The signedness of plain char is implementation-defined; explicitly signed/unsigned
 * integer types retain their specified signedness independently of this model.
 */
public record CppTargetDataModel(int charBits, int shortBits, int intBits, int longBits,
                                 int pointerBits, boolean plainCharSigned) {

    /** Conventional 32-bit int, long and pointer profile with signed plain char. */
    public static final CppTargetDataModel ILP32 = new CppTargetDataModel(8, 16, 32, 32, 32, true);

    /** Conventional 32-bit int, 64-bit long and pointer profile with signed plain char. */
    public static final CppTargetDataModel LP64 = new CppTargetDataModel(8, 16, 32, 64, 64, true);

    /** Stable project default, independent of the JVM and host architecture. */
    public static final CppTargetDataModel DEFAULT = LP64;

    public CppTargetDataModel {
        // Every width describes an integral number of target bytes. Integer ranks cannot
        // decrease in width; the pointer width is independent of integer ranks.
        if (charBits < 8 || shortBits < Math.max(16, charBits)
            || intBits < shortBits || longBits < Math.max(32, intBits)
            || pointerBits <= 0 || shortBits % charBits != 0 || intBits % charBits != 0
            || longBits % charBits != 0 || pointerBits % charBits != 0) {
            throw new IllegalArgumentException("Inconsistent C++ target data model widths");
        }
    }
}
