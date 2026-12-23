/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;

/** C++03 preprocessing-number boundaries, independent of literal conversion or value. */
final class CppPreprocessingNumber {
    private CppPreprocessingNumber() {
    }

    static boolean starts(final int first, final int second) {
        return CppLexer.isDigit(first) || first == '.' && CppLexer.isDigit(second);
    }

    static String read(final IntUnaryOperator peek, final IntSupplier advance) {
        final var spelling = new StringBuilder();
        while (true) {
            final int unit = peek.applyAsInt(0);
            if (unit == '.' || CppLexer.isDigit(unit) || CppLexer.isIdentifierStart(unit)) {
                spelling.append((char) advance.getAsInt());
                // Original C++03 allows an adjacent sign after e/E, not the later p/P extension.
                if ((unit == 'e' || unit == 'E') && (peek.applyAsInt(0) == '+' || peek.applyAsInt(0) == '-')) {
                    spelling.append((char) advance.getAsInt());
                }
            } else {
                final int length = UniversalCharacterName.writtenLength(peek);
                if (length == 0) {
                    return spelling.toString();
                }
                for (int index = 0; index < length; index++) {
                    spelling.append((char) advance.getAsInt());
                }
            }
        }
    }
}
