/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

/** Builds one narrow preprocessing string token from the original argument token spellings. */
final class MacroStringization {
    private final StringBuilder text = new StringBuilder("\"");
    private boolean first = true;

    void append(final String spelling, final boolean separated, final boolean literal) {
        if (!first && separated) {
            text.append(' ');
        }
        first = false;
        for (int offset = 0; offset < spelling.length(); offset++) {
            final char unit = spelling.charAt(offset);
            // C++03 has no C99 exception for the backslash starting a UCN inside a literal.
            // Outside a literal, the original token spelling is copied without escaping.
            if (literal && (unit == '"' || unit == '\\')) {
                text.append('\\');
            }
            text.append(unit);
        }
    }

    String finish() {
        final String spelling = text.append('"').toString();
        try {
            // Reject an invalid *result*, not a raw argument that happens to contain an escape.
            // This is a static profile decision for C++03's undefined case. A consumer such as
            // computed #include must never interpret an invalid stringization as a header path.
            if (!completeLiteral(spelling)) {
                throw new InvalidResult();
            }
            CppStringDecoder.decodeText(spelling, false, '"');
        } catch (final IllegalArgumentException failure) {
            throw new InvalidResult();
        }
        return spelling;
    }

    private static boolean completeLiteral(final String spelling) {
        // This token was created in phase four. Check its delimiter boundary directly:
        // re-running the source lexer here could translate a trigraph created after phase one.
        for (int index = 1; index < spelling.length(); index++) {
            final char unit = spelling.charAt(index);
            if (unit == '\r' || unit == '\n') {
                return false;
            }
            if (unit == '\\') {
                if (++index >= spelling.length() || spelling.charAt(index) == '\r' || spelling.charAt(index) == '\n') {
                    return false;
                }
            } else if (unit == '"') {
                return index == spelling.length() - 1;
            }
        }
        return false;
    }

    static final class InvalidResult extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private InvalidResult() {
            super("invalidStringization");
        }
    }
}
