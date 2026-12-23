/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import java.util.function.IntUnaryOperator;

/** The original C++03 UCN spelling and scalar-value rules, independent of context. */
final class UniversalCharacterName {
    private UniversalCharacterName() {
    }

    record Decoded(int value, int end) {
    }

    /** Offsets refer to the logical token spelling, not its physical source. */
    static final class Invalid extends IllegalArgumentException {
        private final int start;
        private final int end;
        private final String spelling;
        private final String reason;

        Invalid(final String text, final int start, final int end, final String reason) {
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

    /** Phase-three recognition checks shape only; never normalizes an identifier. */
    static int writtenLength(final IntUnaryOperator peek) {
        if (peek.applyAsInt(0) != '\\') {
            return 0;
        }
        final int digits = digits(peek.applyAsInt(1));
        for (int offset = 2; offset < digits + 2; offset++) {
            if (hex(peek.applyAsInt(offset)) < 0) {
                return 0;
            }
        }
        return digits == 0 ? 0 : digits + 2;
    }

    static Decoded decode(final String text, final int start, final int limit) {
        final int digits = digits(text.charAt(start + 1));
        int end = start + 2;
        long value = 0;
        // Eight hex digits can exceed a signed int; accumulate before validating.
        while (end < limit && end < start + 2 + digits) {
            final int digit = hex(text.charAt(end));
            if (digit < 0) {
                break;
            }
            value = value * 16 + digit;
            end++;
        }
        final String reason;
        if (digits == 0 || end != start + 2 + digits) {
            reason = "incomplete";
        } else if (value < 0x20 || value >= 0x7F && value <= 0x9F) {
            reason = "control";
        } else if (value > Character.MAX_CODE_POINT) {
            reason = "outOfRange";
        } else if (value >= 0xD800 && value <= 0xDFFF) {
            reason = "surrogate";
        } else if (CppSourceCharacters.isBasic((int) value)) {
            reason = "basicSource";
        } else {
            return new Decoded((int) value, end);
        }
        throw new Invalid(text, start, end, reason);
    }

    private static int digits(final int unit) {
        return switch (unit) {
            case 'u' -> 4;
            case 'U' -> 8;
            default -> 0;
        };
    }

    private static int hex(final int unit) {
        if (unit >= '0' && unit <= '9') {
            return unit - '0';
        }
        if (unit >= 'A' && unit <= 'F') {
            return unit - 'A' + 10;
        }
        return unit >= 'a' && unit <= 'f' ? unit - 'a' + 10 : -1;
    }
}
