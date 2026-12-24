/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringLiteral;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/** Decodes one C++03 token, without concatenating adjacent literals. */
final class CppStringDecoder {
    private CppStringDecoder() {
    }

    static StringLiteral decode(final CppToken token, final CppCharacterProfile profile) {
        final boolean wide = token.kind() == CppToken.Kind.WIDE_STRING_LITERAL;
        return StringLiteral.token(token.fragment(), decodeText(token.spelling(), wide, '"', profile), wide, token.spelling());
    }

    /** Token-local ordinary string units, without a terminator until the whole run is concatenated. */
    record DecodedToken(StringLiteral literal, List<BigInteger> codes) { }

    static DecodedToken decodeExecutionToken(final CppToken token, final CppTargetDataModel model) {
        final boolean wide = token.kind() == CppToken.Kind.WIDE_STRING_LITERAL;
        final var execution = new ExecutionUnits(model, wide, true);
        final String decoded = decodeText(token.spelling(), wide, '"', model.characterProfile(), execution);
        final List<BigInteger> units = execution.codes();
        final StringLiteral literal;
        if (decoded == null) {
            // A recovered raw-only token can still expose exact units; only the
            // whole successful literal is eligible for semantic array typing.
            final List<BigInteger> terminated;
            if (units == null) {
                terminated = null;
            } else {
                terminated = new ArrayList<>(units);
                terminated.add(BigInteger.ZERO);
            }
            literal = StringLiteral.rawToken(token.fragment(), wide, token.spelling(), terminated);
        } else {
            literal = StringLiteral.token(token.fragment(), decoded, wide, token.spelling());
        }
        return new DecodedToken(literal, units);
    }

    /** Character tokens use the same numeric storage policy, never the narrow string multibyte mapping. */
    record DecodedCharacter(String text, List<BigInteger> codes) { }

    static DecodedCharacter decodeExecutionCharacter(final CppToken token, final CppTargetDataModel model) {
        final boolean wide = token.kind() == CppToken.Kind.WIDE_CHARACTER_LITERAL;
        final var execution = new ExecutionUnits(model, wide, false);
        final String decoded = decodeText(token.spelling(), wide, '\'', model.characterProfile(), execution);
        final var codes = execution.codes();
        if (codes == null || codes.isEmpty()) {
            throw new IllegalArgumentException("Character literal has no complete execution-code sequence");
        }
        return new DecodedCharacter(decoded, codes);
    }

    private static final class ExecutionUnits {
        private final CppCharacterProfile profile;
        private final boolean wide;
        private final boolean utf8;
        private final int rawBits;
        private final List<BigInteger> units = new ArrayList<>();
        private boolean mapped = true;
        private boolean projectionAvailable = true;

        ExecutionUnits(final CppTargetDataModel model, final boolean wide, final boolean ordinaryString) {
            this.profile = model.characterProfile();
            this.wide = wide;
            this.utf8 = ordinaryString && !wide && model.narrowStringEncoding() == CppNarrowStringEncoding.UTF8;
            final var layout = CppIntegralType.WCHAR_T.layout(model).orElseThrow();
            this.rawBits = wide ? layout.bits() - (layout.signedness() == CppIntegralType.Signedness.SIGNED ? 1 : 0)
                : model.charBits();
        }

        void scalar(final int point) {
            if (mapped) {
                try {
                    if (utf8) {
                        appendUtf8(point);
                    } else {
                        units.add(profile.characterCode(point, wide));
                    }
                } catch (final IllegalArgumentException unknown) {
                    // Keep historical accepted decoded syntax, notably generated
                    // strings in preprocessing regressions, without inventing codes.
                    mapped = false;
                }
            }
        }

        private void appendUtf8(final int point) {
            // Do not let a host encoder silently substitute an invalid source scalar.
            if (point < 0 || point > 0x10ffff || point >= 0xd800 && point <= 0xdfff) {
                mapped = false;
                return;
            }
            if (point < 0x80) {
                raw(point);
                return;
            }
            final int continuation = point < 0x800 ? 1 : point < 0x10000 ? 2 : 3;
            final int prefix = continuation == 1 ? 0xc0 : continuation == 2 ? 0xe0 : 0xf0;
            raw(prefix | point >>> (6 * continuation));
            for (int shift = continuation - 1; shift >= 0; shift--) {
                raw(0x80 | (point >>> (6 * shift) & 0x3f));
            }
        }

        void raw(final int value) {
            raw(BigInteger.valueOf(value));
        }

        void raw(final BigInteger value) {
            if (mapped) {
                units.add(value);
            }
        }

        void rawWithoutProjection(final BigInteger value) {
            projectionAvailable = false;
            raw(value);
        }

        List<BigInteger> codes() { return mapped ? List.copyOf(units) : null; }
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

    /** Legacy text-only decoder, independent of the ordinary execution-unit policy. */
    static String decodeText(final String text, final boolean wide, final char quote,
                             final CppCharacterProfile profile) {
        return decodeText(text, wide, quote, profile, null);
    }

    private static String decodeText(final String text, final boolean wide, final char quote,
                                     final CppCharacterProfile profile, final ExecutionUnits execution) {
        final int end = text.length() - 1;
        if (end <= (wide ? 1 : 0) || text.charAt(end) != quote) {
            throw new IllegalArgumentException("Missing closing quote");
        }
        final CppExecutionEncoding encoding = profile == null ? null : wide ? profile.wide() : profile.narrow();
        final int maximum = execution != null || encoding == null ? Character.MAX_CODE_POINT : encoding.maximumCode();
        final StringBuilder value = new StringBuilder();
        for (int index = wide ? 2 : 1; index < end; index++) {
            final char item = text.charAt(index);
            if (item != '\\') {
                if (execution == null) {
                    value.append(item);
                } else {
                    final int point = text.codePointAt(index);
                    appendScalar(value, execution, point);
                    index += Character.charCount(point) - 1;
                }
                continue;
            }
            final int start = index;
            if (++index >= end) {
                throw new InvalidEscape(text, start, end, "incompleteEscape");
            }
            final char escape = text.charAt(index);
            switch (escape) {
                case '\'', '"', '?', '\\' -> appendScalar(value, execution, escape);
                case 'a' -> appendScalar(value, execution, '\u0007');
                case 'b' -> appendScalar(value, execution, '\b');
                case 'f' -> appendScalar(value, execution, '\f');
                case 'n' -> appendScalar(value, execution, '\n');
                case 'r' -> appendScalar(value, execution, '\r');
                case 't' -> appendScalar(value, execution, '\t');
                case 'v' -> appendScalar(value, execution, '\u000b');
                case 'u', 'U' -> {
                    final var name = UniversalCharacterName.decode(text, index - 1, end);
                    appendScalar(value, execution, name.value());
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
                    long magnitudeBits = 0;
                    int firstNonzero = -1;
                    final int bitsPerDigit = octal ? 3 : 4;
                    while (position < end && position - first < max) {
                        final char unit = text.charAt(position);
                        final int digit = unit <= 127 ? Character.digit(unit, radix) : -1;
                        if (digit < 0) {
                            break;
                        }
                        if (magnitudeBits != 0) {
                            magnitudeBits += bitsPerDigit;
                        } else if (digit != 0) {
                            firstNonzero = position;
                            magnitudeBits = Integer.SIZE - Integer.numberOfLeadingZeros(digit);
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
                    if (execution != null) {
                        // A string numeric escape is one raw target unit, not a
                        // source scalar to encode or replace via the fallback map.
                        if (magnitudeBits > execution.rawBits) {
                            throw new InvalidEscape(text, start, position, "numericEscapeOutOfRange");
                        }
                        if (outOfRange || result >= 0xd800 && result <= 0xdfff) {
                            // The target width is already proven. Only now materialize
                            // a magnitude beyond the Unicode scalar projection, ignoring
                            // arbitrarily many leading zero digits.
                            final BigInteger raw = outOfRange
                                ? new BigInteger(text.substring(firstNonzero, position), radix) : BigInteger.valueOf(result);
                            execution.rawWithoutProjection(raw);
                        } else {
                            value.appendCodePoint(result);
                            execution.raw(result);
                        }
                    } else {
                        // Preserve the legacy text-only/preprocessing policy exactly.
                        if (outOfRange || encoding != null && !encoding.supports(result)) {
                            throw new InvalidEscape(text, start, position, "numericEscapeOutOfRange");
                        }
                        value.appendCodePoint(result);
                    }
                    index = position - 1;
                }
            }
        }
        return execution == null || execution.projectionAvailable ? value.toString() : null;
    }
    private static void appendScalar(final StringBuilder value, final ExecutionUnits execution, final int point) {
        value.appendCodePoint(point);
        if (execution != null) {
            execution.scalar(point);
        }
    }
}
