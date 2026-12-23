/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/** The finite C++03 table of unqualified fundamental type-specifier combinations. */
public final class CppBaseTypeSpecifiers {
    private CppBaseTypeSpecifiers() { }

    public static boolean fundamental(final Kind kind) {
        return switch (kind) {
            case BOOL, CHAR, DOUBLE, FLOAT, INT, LONG, SHORT, SIGNED, UNSIGNED, VOID, WCHAR_T -> true;
            default -> false;
        };
    }

    /** Normalizes a nonempty sequence without dropping repeated or incompatible words. */
    public static Optional<String> fundamentalName(final List<Kind> words) {
        if (words.isEmpty() || words.stream().anyMatch(word -> !fundamental(word))) {
            return Optional.empty();
        }
        final var kinds = EnumSet.noneOf(Kind.class);
        kinds.addAll(words);
        if (kinds.size() != words.size()) {
            return Optional.empty(); // C++03 has no long long or repeated sign specifier.
        }
        final boolean signed = kinds.remove(Kind.SIGNED);
        final boolean unsigned = kinds.remove(Kind.UNSIGNED);
        if (signed && unsigned) {
            return Optional.empty();
        }
        final boolean longer = kinds.remove(Kind.LONG);
        final boolean shorter = kinds.remove(Kind.SHORT);
        if (longer && shorter) {
            return Optional.empty();
        }
        if (kinds.isEmpty() || kinds.equals(EnumSet.of(Kind.INT))) {
            return Optional.of((unsigned ? "unsigned " : "") + (longer ? "long" : shorter ? "short" : "int"));
        }
        if (kinds.equals(EnumSet.of(Kind.CHAR)) && !longer && !shorter) {
            return Optional.of(unsigned ? "unsigned char" : signed ? "signed char" : "char");
        }
        if (kinds.equals(EnumSet.of(Kind.DOUBLE)) && !signed && !unsigned && !shorter) {
            return Optional.of(longer ? "long double" : "double");
        }
        if (!signed && !unsigned && !longer && !shorter && kinds.size() == 1) {
            return switch (kinds.iterator().next()) {
                case BOOL -> Optional.of("bool");
                case FLOAT -> Optional.of("float");
                case WCHAR_T -> Optional.of("wchar_t");
                case VOID -> Optional.of("void");
                default -> Optional.empty();
            };
        }
        return Optional.empty();
    }
}
