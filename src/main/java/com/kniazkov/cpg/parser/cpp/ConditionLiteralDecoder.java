/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.cpp.ConditionOperand;
import java.math.BigInteger;
import java.util.Locale;
import java.util.regex.Pattern;

/** Decodes individual literals in the default C++03 preprocessing target, without doing arithmetic. */
final class ConditionLiteralDecoder {
    private static final BigInteger SIGNED_MAX = BigInteger.ONE.shiftLeft(63).subtract(BigInteger.ONE);
    private static final BigInteger UNSIGNED_MAX = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
    static final Pattern INTEGER = Pattern.compile(
        "(0[xX][0-9a-fA-F]+|0[0-7]*|[1-9][0-9]*)([uU][lL]?|[lL][uU]?)?");

    private ConditionLiteralDecoder() {
    }

    static ConditionOperand decode(final Fragment range, final String spelling, final String normalized, final int index) {
        if (spelling.startsWith("'") || spelling.startsWith("L'")) {
            final boolean wide = spelling.startsWith("L");
            final String decoded = CppStringDecoder.decodeText(spelling, wide, '\'');
            return new ConditionOperand(range, spelling, BigInteger.valueOf(characterValue(decoded, wide)), false,
                wide ? "wideCharacter" : "character", index);
        }
        if (spelling.equals("true") || spelling.equals("false")) {
            return new ConditionOperand(range, spelling, spelling.equals("true") ? BigInteger.ONE : BigInteger.ZERO,
                false, "boolean", index);
        }
        if (normalized.equals("0") && !spelling.equals("0")) {
            return new ConditionOperand(range, spelling, BigInteger.ZERO, false, "identifierZero", index);
        }
        if (normalized.isEmpty() || !Character.isDigit(normalized.charAt(0))) {
            return null;
        }
        final var matcher = INTEGER.matcher(normalized);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid integer spelling");
        }
        final String numeral = matcher.group(1);
        final String suffix = matcher.group(2) == null ? "" : matcher.group(2).toLowerCase(Locale.ROOT);
        final boolean hex = numeral.startsWith("0x") || numeral.startsWith("0X");
        final boolean decimal = numeral.charAt(0) != '0';
        final int radix = hex ? 16 : decimal ? 10 : 8;
        final var value = new BigInteger(hex ? numeral.substring(2) : numeral, radix);
        final boolean exceedsSigned = value.compareTo(SIGNED_MAX) > 0;
        final boolean unsigned = suffix.contains("u") || exceedsSigned && (!decimal || suffix.contains("l"));
        if (value.compareTo(unsigned ? UNSIGNED_MAX : SIGNED_MAX) > 0) {
            throw new IllegalArgumentException("Integer not representable in the default profile");
        }
        return new ConditionOperand(range, spelling, value, unsigned, "integer", index);
    }
    private static int characterValue(final String decoded, final boolean wide) {
        if (decoded.isEmpty()) {
            throw new IllegalArgumentException("Empty character literal");
        }
        int value = 0;
        for (int offset = 0; offset < decoded.length();) {
            final int code = decoded.codePointAt(offset);
            // Validate every unit, even those that will fall out of the narrow packing window.
            if (!(wide ? CppExecutionEncoding.UNICODE_SCALAR : CppExecutionEncoding.LATIN1).supports(code)) {
                throw new IllegalArgumentException("Character not representable in the default profile");
            }
            // Java int retains the last four bytes; widening the result sign-extends the packed value.
            value = wide ? code : (value << 8) | code;
            offset += Character.charCount(code);
        }
        return value;
    }

}
