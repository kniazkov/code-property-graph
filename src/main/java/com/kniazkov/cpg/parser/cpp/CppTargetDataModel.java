/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.analysis.CppIntegralType.Signedness;
import java.util.Objects;

/**
 * Immutable C++03 ordinary-language integer and pointer widths, in bits.
 * The signedness of plain char is implementation-defined; explicitly signed/unsigned
 * integer types retain their specified signedness independently of this model.
 */
public record CppTargetDataModel(int charBits, int shortBits, int intBits, int longBits,
                                 int pointerBits, boolean plainCharSigned, CppCharacterProfile characterProfile,
                                 CppFloatingProfile floatingProfile, CppNarrowStringEncoding narrowStringEncoding) {

    /** Conventional 32-bit int, long and pointer profile with signed plain char. */
    public static final CppTargetDataModel ILP32 = new CppTargetDataModel(8, 16, 32, 32, 32, true);

    /** Conventional 32-bit int, 64-bit long and pointer profile with signed plain char. */
    public static final CppTargetDataModel LP64 = new CppTargetDataModel(8, 16, 32, 64, 64, true);

    /** Stable project default, independent of the JVM and host architecture. */
    public static final CppTargetDataModel DEFAULT = LP64;

    /** Source-compatible constructor; older graphs and clients retain the historical profile. */
    public CppTargetDataModel(final int charBits, final int shortBits, final int intBits, final int longBits,
                              final int pointerBits, final boolean plainCharSigned) {
        this(charBits, shortBits, intBits, longBits, pointerBits, plainCharSigned,
            CppCharacterProfile.defaultForIntWidth(intBits), CppFloatingProfile.DEFAULT);
    }

    /** Existing clients that specify a character profile retain the fixed default floating profile. */
    public CppTargetDataModel(final int charBits, final int shortBits, final int intBits, final int longBits,
                              final int pointerBits, final boolean plainCharSigned, final CppCharacterProfile characterProfile) {
        this(charBits, shortBits, intBits, longBits, pointerBits, plainCharSigned, characterProfile, CppFloatingProfile.DEFAULT);
    }

    /** Source-compatible constructor retains single-code strings. */
    public CppTargetDataModel(final int charBits, final int shortBits, final int intBits, final int longBits,
                              final int pointerBits, final boolean plainCharSigned, final CppCharacterProfile characterProfile,
                              final CppFloatingProfile floatingProfile) {
        this(charBits, shortBits, intBits, longBits, pointerBits, plainCharSigned, characterProfile, floatingProfile,
            CppNarrowStringEncoding.SINGLE_CODE);
    }

    public CppTargetDataModel {
        // Every width describes an integral number of target bytes. Integer ranks cannot
        // decrease in width; the pointer width is independent of integer ranks.
        if (charBits < 8 || shortBits < Math.max(16, charBits)
            || intBits < shortBits || longBits < Math.max(32, intBits)
            || pointerBits <= 0 || shortBits % charBits != 0 || intBits % charBits != 0
            || longBits % charBits != 0 || pointerBits % charBits != 0) {
            throw new IllegalArgumentException("Inconsistent C++ target data model widths");
        }
        Objects.requireNonNull(characterProfile, "characterProfile");
        Objects.requireNonNull(floatingProfile, "floatingProfile");
        Objects.requireNonNull(narrowStringEncoding, "narrowStringEncoding");
        if (narrowStringEncoding == CppNarrowStringEncoding.UTF8 && charBits != 8) {
            throw new IllegalArgumentException("UTF-8 string encoding requires eight-bit char storage");
        }
        final var underlying = characterProfile.wideUnderlying();
        final int wideBits = switch (underlying.rank().orElseThrow()) {
            case CHAR -> charBits;
            case SHORT -> shortBits;
            case INT -> intBits;
            case LONG -> longBits;
        };
        final int required = Integer.SIZE - Integer.numberOfLeadingZeros(characterProfile.wide().maximumCode())
            + (underlying.signedness().orElseThrow() == Signedness.SIGNED ? 1 : 0);
        if (wideBits < required) {
            throw new IllegalArgumentException("wchar_t underlying type cannot represent the wide execution set");
        }
        // Explicit fallback codes must themselves fit the selected nonnegative signed/unsigned range.
        // This differs from reinterpreting a primary encoding's high-bit raw code as signed char.
        final int narrowValueBits = charBits - (plainCharSigned ? 1 : 0);
        final int wideValueBits = wideBits - (underlying.signedness().orElseThrow() == Signedness.SIGNED ? 1 : 0);
        if (characterProfile.fallback().narrow().values().stream().anyMatch(code -> code.bitLength() > narrowValueBits)
            || characterProfile.fallback().wide().values().stream().anyMatch(code -> code.bitLength() > wideValueBits)) {
            throw new IllegalArgumentException("Character fallback code is not representable by the target type");
        }
    }

    /** Returns a target with a different ordinary-language character profile. */
    public CppTargetDataModel withCharacterProfile(final CppCharacterProfile profile) {
        return new CppTargetDataModel(charBits, shortBits, intBits, longBits, pointerBits, plainCharSigned, profile, floatingProfile, narrowStringEncoding);
    }

    /** Returns a target with a different implementation-defined plain char signedness. */
    public CppTargetDataModel withPlainCharSigned(final boolean signed) {
        return new CppTargetDataModel(charBits, shortBits, intBits, longBits, pointerBits, signed, characterProfile, floatingProfile, narrowStringEncoding);
    }

    public CppTargetDataModel withFloatingProfile(final CppFloatingProfile profile) {
        return new CppTargetDataModel(charBits, shortBits, intBits, longBits, pointerBits, plainCharSigned, characterProfile, profile, narrowStringEncoding);
    }

    public CppTargetDataModel withNarrowStringEncoding(final CppNarrowStringEncoding encoding) {
        return new CppTargetDataModel(charBits, shortBits, intBits, longBits, pointerBits, plainCharSigned,
            characterProfile, floatingProfile, encoding);
    }

    public boolean hasCustomFloatingProfile() {
        return !floatingProfile.equals(CppFloatingProfile.DEFAULT);
    }

    /** Tests whether the optional character metadata is necessary to preserve this target. */
    public boolean hasCustomCharacterProfile() {
        return !characterProfile.equals(CppCharacterProfile.defaultForIntWidth(intBits));
    }
}
