/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import java.math.BigInteger;
import java.util.Objects;

/** Exact C++03 integer-literal spelling, before selection of a target integer type. */
public record CppIntegerLiteralForm(Base base, Suffix suffix, BigInteger magnitude) {
    public CppIntegerLiteralForm {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(suffix, "suffix");
        Objects.requireNonNull(magnitude, "magnitude");
        if (magnitude.signum() < 0) {
            throw new IllegalArgumentException("Integer literal magnitude must be nonnegative");
        }
    }

    /** The C++03 base forms and their numeric radices. */
    public enum Base {
        DECIMAL(10), OCTAL(8), HEXADECIMAL(16);

        private final int radix;

        Base(final int radix) {
            this.radix = radix;
        }

        public int radix() {
            return radix;
        }
    }

    /** The two C++03 suffix letters, independently of their order or case. */
    public enum Suffix {
        NONE, UNSIGNED, LONG, UNSIGNED_LONG
    }

    /** Parses one already bounded candidate without narrowing its magnitude or choosing a type. */
    public static CppIntegerLiteralForm parse(final String spelling) {
        if (spelling.isEmpty() || !CppLexer.isDigit(spelling.charAt(0))) {
            throw new Invalid("integerDigits");
        }
        final boolean hexadecimal = spelling.startsWith("0x") || spelling.startsWith("0X");
        final Base base = hexadecimal ? Base.HEXADECIMAL : spelling.charAt(0) == '0' ? Base.OCTAL : Base.DECIMAL;
        final int first = hexadecimal ? 2 : 0;
        int end = first;
        while (end < spelling.length() && digit(spelling.charAt(end), base)) {
            end++;
        }
        if (end == first) {
            throw new Invalid("hexadecimalDigits");
        }
        if (base == Base.OCTAL && end < spelling.length() && CppLexer.isDigit(spelling.charAt(end))) {
            // An out-of-base digit is not a suffix; never silently parse the preceding octal prefix.
            throw new Invalid("octalDigit");
        }
        boolean unsigned = false;
        boolean wide = false;
        for (int index = end; index < spelling.length(); index++) {
            final char unit = spelling.charAt(index);
            if ((unit == 'u' || unit == 'U') && !unsigned) {
                unsigned = true;
            } else if ((unit == 'l' || unit == 'L') && !wide) {
                wide = true;
            } else {
                // C++03 has no long-long suffix; even differently cased duplicates are invalid.
                throw new Invalid("integerSuffix");
            }
        }
        final Suffix suffix = unsigned ? wide ? Suffix.UNSIGNED_LONG : Suffix.UNSIGNED
            : wide ? Suffix.LONG : Suffix.NONE;
        return new CppIntegerLiteralForm(base, suffix, new BigInteger(spelling.substring(first, end), base.radix()));
    }

    private static boolean digit(final char unit, final Base base) {
        return switch (base) {
            case DECIMAL -> CppLexer.isDigit(unit);
            case OCTAL -> unit >= '0' && unit <= '7';
            case HEXADECIMAL -> CppLexer.isDigit(unit) || unit >= 'a' && unit <= 'f' || unit >= 'A' && unit <= 'F';
        };
    }

    /** Stable source-form failure, distinct from a target representability failure. */
    public static final class Invalid extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        private final String constraint;

        private Invalid(final String constraint) {
            super("Invalid C++03 integer literal: " + constraint);
            this.constraint = constraint;
        }

        public String constraint() {
            return constraint;
        }
    }
}
