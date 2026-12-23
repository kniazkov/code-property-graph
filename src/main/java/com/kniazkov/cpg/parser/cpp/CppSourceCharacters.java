/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

/** The C++03 basic source character set, independent of the host's locale or encoding. */
public final class CppSourceCharacters {
    private static final String PUNCTUATION = "_{}[]#()<>%:;.?*+-/^&|~!=,\\\"'";

    private CppSourceCharacters() { }

    /**
     * Tests membership in the 96-character basic source set. This is not a restriction
     * on physical source input: other characters can occur, for example, in comments.
     */
    public static boolean isBasic(final int unit) {
        return isIdentifierStart(unit) || isDigit(unit) || isBasicWhitespace(unit)
            || PUNCTUATION.indexOf(unit) >= 0;
    }

    static boolean isBasicWhitespace(final int unit) {
        return unit == ' ' || unit >= '\t' && unit <= '\f';
    }

    static boolean isIdentifierStart(final int unit) {
        return unit == '_' || unit >= 'a' && unit <= 'z' || unit >= 'A' && unit <= 'Z';
    }

    static boolean isDigit(final int unit) {
        return unit >= '0' && unit <= '9';
    }
}
