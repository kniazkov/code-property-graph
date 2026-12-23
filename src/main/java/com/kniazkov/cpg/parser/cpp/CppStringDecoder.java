/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;

/** Decodes one C++03 token, without concatenating adjacent literals. */
final class CppStringDecoder {
    private CppStringDecoder() {
    }

    static StringLiteral decode(final CppToken token) {
        final boolean wide = token.kind() == CppToken.Kind.WIDE_STRING_LITERAL;
        return new StringLiteral(token.fragment(), decodeText(token.spelling(), wide, '"'), wide);
    }

    /** Map a logical escape onto its actual written units, not a generated invocation's text. */
    static Fragment errorFragment(final CppToken token, final UniversalCharacterName.Invalid error) {
        final Fragment range = token.fragment();
        if (!(range.source() instanceof StringSource) && !(range.source() instanceof CppSyntaxInput.Occurrence)) {
            return range;
        }
        final var input = new SplicedSource(new StringSource(range.source().text(range)));
        int start = 0;
        int end = 0;
        for (int index = 0; index < token.spelling().length(); index++) {
            final var mark = input.mark();
            if (index == error.start()) {
                start = input.physicalOffset();
            }
            if (input.advance() != token.spelling().charAt(index)) {
                return range;
            }
            if (index + 1 == error.end()) {
                end = input.fragmentFrom(mark).end().offset();
            }
        }
        if (input.peek(0) != -1) {
            return range;
        }
        final StringSource physical = range.source() instanceof StringSource original ? original
            : ((CppSyntaxInput.Occurrence) range.source()).physical();
        final int offset = range.begin().offset();
        final Fragment mapped = physical.fragment(offset + start, offset + end);
        return range.source() instanceof CppSyntaxInput.Occurrence occurrence ? occurrence.locate(mapped) : mapped;
    }

    /** Shared escape decoding; the caller chooses the delimiter and execution-character profile. */
    static String decodeText(final String text, final boolean wide, final char quote) {
        final int end = text.length() - 1;
        if (end <= (wide ? 1 : 0) || text.charAt(end) != quote) {
            throw new IllegalArgumentException("Missing closing quote");
        }
        final StringBuilder value = new StringBuilder();
        for (int index = wide ? 2 : 1; index < end; index++) {
            final char item = text.charAt(index);
            if (item != '\\') {
                value.append(item);
                continue;
            }
            if (++index >= end) {
                throw new IllegalArgumentException("Incomplete escape");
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
                        throw new IllegalArgumentException("Unsupported escape");
                    }
                    final int first = octal ? index : index + 1;
                    final int radix = octal ? 8 : 16;
                    final int max = octal ? 3 : end;
                    int position = first;
                    int result = 0;
                    while (position < end && position - first < max) {
                        final char unit = text.charAt(position);
                        final int digit = unit <= 127 ? Character.digit(unit, radix) : -1;
                        if (digit < 0) {
                            break;
                        }
                        result = result * radix + digit;
                        if (result > Character.MAX_CODE_POINT) {
                            throw new IllegalArgumentException("Escape exceeds string model");
                        }
                        position++;
                    }
                    if (position == first) {
                        throw new IllegalArgumentException("Invalid numeric escape");
                    }
                    value.appendCodePoint(result);
                    index = position - 1;
                }
            }
        }
        return value.toString();
    }
}
