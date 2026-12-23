/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;

/** Recognizes quoted token boundaries without decoding escape sequences or assigning values. */
final class CppQuotedToken {
    private CppQuotedToken() {
    }

    static boolean starts(final int first, final int second) {
        return first == '\'' || first == '"' || first == 'L' && (second == '\'' || second == '"');
    }

    static boolean character(final String spelling) {
        return spelling.startsWith("'") || spelling.startsWith("L'");
    }

    /** Returns null when no complete quoted token fits; the caller rolls back the cursor. */
    static String read(final IntUnaryOperator peek, final IntSupplier advance) {
        final var spelling = new StringBuilder();
        if (peek.applyAsInt(0) == 'L') {
            spelling.append((char) advance.getAsInt());
        }
        final int quote = advance.getAsInt();
        spelling.append((char) quote);
        final int opener = spelling.length();
        while (peek.applyAsInt(0) >= 0 && peek.applyAsInt(0) != '\r' && peek.applyAsInt(0) != '\n') {
            final int unit = advance.getAsInt();
            if (unit == quote) {
                // Unlike a string, a character literal needs at least one c-char.
                return quote == '\'' && spelling.length() == opener ? null : spelling.append((char) unit).toString();
            }
            spelling.append((char) unit);
            if (unit == '\\' && peek.applyAsInt(0) >= 0 && peek.applyAsInt(0) != '\r'
                && peek.applyAsInt(0) != '\n') {
                spelling.append((char) advance.getAsInt());
            }
        }
        return null;
    }
}
