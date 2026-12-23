/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.FloatingLiteral;
import java.math.BigInteger;

/** The original C++03 decimal floating spelling, without evaluating a host floating-point value. */
public record CppFloatingLiteralForm(String mantissa, BigInteger exponent, FloatingLiteral.Precision precision) {
    /** Recognizes a complete already bounded phase-three number without allocating its exact magnitude. */
    static boolean matches(final String spelling) {
        try {
            scan(spelling);
            return true;
        } catch (final Invalid ignored) {
            return false;
        }
    }

    /** Whether a malformed bounded candidate visibly attempts the decimal floating grammar. */
    static boolean attemptsFloating(final String spelling) {
        int position = 0;
        while (position < spelling.length() && CppLexer.isDigit(spelling.charAt(position))) {
            position++;
        }
        // Hexadecimal integers can contain e/E as digits, but hexadecimal floats are not C++03.
        return position < spelling.length() && (spelling.charAt(position) == '.'
            || spelling.charAt(position) == 'e' || spelling.charAt(position) == 'E');
    }

    public static CppFloatingLiteralForm parse(final String spelling) {
        final Bounds bounds = scan(spelling);
        // Parse only the literal's written digits. Never materialize 10^exponent, use a
        // bounded BigDecimal scale, or round through Java floating point.
        final BigInteger exponent = bounds.exponentStart() == bounds.exponentEnd() ? BigInteger.ZERO
            : new BigInteger(spelling.substring(bounds.exponentStart(), bounds.exponentEnd()));
        return new CppFloatingLiteralForm(spelling.substring(0, bounds.mantissaEnd()), exponent, bounds.precision());
    }

    private static Bounds scan(final String text) {
        int position = digits(text, 0);
        final boolean integerDigits = position != 0;
        final boolean point = position < text.length() && text.charAt(position) == '.';
        if (point) {
            position++;
            final int start = position;
            position = digits(text, position);
            if (!integerDigits && position == start) {
                throw new Invalid("floatingMantissaDigits");
            }
        } else if (!integerDigits) {
            throw new Invalid("floatingMantissaDigits");
        }
        final int mantissaEnd = position;
        final boolean exponentPresent = position < text.length()
            && (text.charAt(position) == 'e' || text.charAt(position) == 'E');
        int exponentStart = position;
        int exponentEnd = position;
        if (exponentPresent) {
            position++;
            exponentStart = position;
            if (position < text.length() && (text.charAt(position) == '+' || text.charAt(position) == '-')) {
                position++;
            }
            final int first = position;
            position = digits(text, position);
            if (position == first) {
                throw new Invalid("floatingExponentDigits");
            }
            exponentEnd = position;
        }
        if (!point && !exponentPresent) {
            throw new Invalid("floatingPointOrExponent");
        }
        final FloatingLiteral.Precision precision;
        if (position == text.length()) {
            precision = FloatingLiteral.Precision.DOUBLE;
        } else if (position + 1 == text.length()) {
            precision = switch (text.charAt(position)) {
                case 'f', 'F' -> FloatingLiteral.Precision.FLOAT;
                case 'l', 'L' -> FloatingLiteral.Precision.LONG_DOUBLE;
                default -> throw new Invalid("floatingSuffix");
            };
        } else {
            throw new Invalid("floatingSuffix");
        }
        return new Bounds(mantissaEnd, exponentStart, exponentEnd, precision);
    }

    private static int digits(final String text, final int first) {
        int position = first;
        while (position < text.length() && CppLexer.isDigit(text.charAt(position))) {
            position++;
        }
        return position;
    }

    private record Bounds(int mantissaEnd, int exponentStart, int exponentEnd, FloatingLiteral.Precision precision) { }

    /** A source-form failure, distinct from representability in a future floating target profile. */
    public static final class Invalid extends IllegalArgumentException {
        private final String constraint;

        Invalid(final String constraint) {
            super("Invalid C++03 floating literal: " + constraint);
            this.constraint = constraint;
        }

        public String constraint() {
            return constraint;
        }
    }
}
