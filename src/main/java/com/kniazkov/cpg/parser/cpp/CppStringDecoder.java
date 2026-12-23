/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringLiteral;

/** Decodes one C++03 token, without concatenating adjacent literals. */
final class CppStringDecoder {
    private CppStringDecoder() {
    }

    static StringLiteral decode(final CppToken token, final CppCharacterProfile profile) {
        final boolean wide = token.kind() == CppToken.Kind.WIDE_STRING_LITERAL;
        return StringLiteral.token(token.fragment(), decodeText(token.spelling(), wide, '"', profile), wide, token.spelling());
    }

    static Fragment errorFragment(final CppToken token, final UniversalCharacterName.Invalid error) {
        return token.physicalSubrange(error.start(), error.end());
    }

    /** Logical bounds of one invalid escape, before mapping to its written range. */
    static final class InvalidEscape extends IllegalArgumentException {
        private final int start;
        private final int end;
        private final String spelling;
        private final String reason;

        InvalidEscape(final String text, final int start, final int end, final String reason) {
            super(reason);
            this.start = start;
            this.end = end;
            this.spelling = text.substring(start, end);
            this.reason = reason;
        }

        int start() { return start; }
        int end() { return end; }
        String spelling() { return spelling; }
        String reason() { return reason; }
    }

    /** The historical preprocessing decoder must not depend on ordinary-language target settings. */
    static String decodeText(final String text, final boolean wide, final char quote) {
        return decodeText(text, wide, quote, null);
    }

    /** Shared token-local decoding for ordinary character and string literals. */
    static String decodeText(final String text, final boolean wide, final char quote,
                             final CppCharacterProfile profile) {
        final int end = text.length() - 1;
        if (end <= (wide ? 1 : 0) || text.charAt(end) != quote) {
            throw new IllegalArgumentException("Missing closing quote");
        }
        final CppExecutionEncoding encoding = profile == null ? null : wide ? profile.wide() : profile.narrow();
        final int maximum = encoding == null ? Character.MAX_CODE_POINT : encoding.maximumCode();
        final StringBuilder value = new StringBuilder();
        for (int index = wide ? 2 : 1; index < end; index++) {
            final char item = text.charAt(index);
            if (item != '\\') {
                value.append(item);
                continue;
            }
            final int start = index;
            if (++index >= end) {
                throw new InvalidEscape(text, start, end, "incompleteEscape");
            }
            final char escape = text.charAt(index);
            switch (escape) {
                case '\'', '"', '?', '\\' -> value.append(escape);
                case 'a' -> value.append('\u0007');
                case 'b' -> value.append('\b');
                case 'f' -> value.append('\f');
                case 'n' -> value.append('\n');
                case 'r' -> value.append('\r');
                case 't' -> value.append('\t');
                case 'v' -> value.append('\u000b');
                case 'u', 'U' -> {
                    final var name = UniversalCharacterName.decode(text, index - 1, end);
                    value.appendCodePoint(name.value());
                    index = name.end() - 1;
                }
                default -> {
                    final boolean octal = escape >= '0' && escape <= '7';
                    if (!octal && escape != 'x') {
                        throw new InvalidEscape(text, start, index + 1, "unspecifiedEscape");
                    }
                    final int first = octal ? index : index + 1;
                    final int radix = octal ? 8 : 16;
                    final int max = octal ? 3 : end;
                    int position = first;
                    int result = 0;
                    boolean outOfRange = false;
                    while (position < end && position - first < max) {
                        final char unit = text.charAt(position);
                        final int digit = unit <= 127 ? Character.digit(unit, radix) : -1;
                        if (digit < 0) {
                            break;
                        }
                        // A hexadecimal escape consumes every digit in this token. Once its
                        // magnitude exceeds the representation, keep scanning without overflowing
                        // or allocating an integer proportional to a hostile digit run.
                        if (!outOfRange) {
                            result = result * radix + digit;
                            outOfRange = result > maximum;
                        }
                        position++;
                    }
                    if (position == first) {
                        throw new InvalidEscape(text, start, position, "missingHexDigits");
                    }
                    // Ordinary-language profiles choose rejection rather than truncation for
                    // values outside their execution encoding. Preprocessing keeps its old model.
                    if (outOfRange || encoding != null && !encoding.supports(result)) {
                        throw new InvalidEscape(text, start, position, "numericEscapeOutOfRange");
                    }
                    value.appendCodePoint(result);
                    index = position - 1;
                }
            }
        }
        return value.toString();
    }
}
