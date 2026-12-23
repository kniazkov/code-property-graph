/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.coverage.Statement;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.2/3", title = "Basic Execution Character Sets", missing = {
    "Parse the corpus ordinary and wide character literal expressions and check their values through ordinary-language semantics.",
    "Check implementation-defined execution mappings and locale-specific extended members beyond the selected project profiles."
})
class CppExecutionCharacterSetsStatementTest {

    private static final String BASIC_SOURCE = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        + "_{}[]#()<>%:;.?*+-/^&|~!=,\\\"' \t\u000b\f\n";

    @Test
    void t1NullAndDigitZeroHaveDifferentCodesInBothSets() {
        assertEquals("\0", CppStringDecoder.decodeText("'\\0'", false, '\''));
        assertEquals("0", CppStringDecoder.decodeText("'0'", false, '\''));
        assertEquals("\0", CppStringDecoder.decodeText("L'\\0'", true, '\''));
        for (final var encoding : CppExecutionEncoding.values()) {
            assertEquals(0, encoding.code(0));
            assertEquals(48, encoding.code('0'));
            assertNotEquals(encoding.code(0), encoding.code('0'));
        }
    }

    @Test
    void t2DecimalDigitsAreConsecutive() {
        for (final var encoding : CppExecutionEncoding.values()) {
            for (int digit = 0; digit < 10; ++digit) {
                assertEquals(48 + digit, encoding.code('0' + digit));
            }
        }
        assertEquals("1", CppStringDecoder.decodeText("'1'", false, '\''));
        assertEquals(1, CppExecutionEncoding.LATIN1.code('1') - CppExecutionEncoding.LATIN1.code('0'));
    }

    @Test
    void t3BasicSetsHaveDistinctNonnegativeCodesAndExtendedSetsAreSupersets() {
        assertEquals(96, BASIC_SOURCE.codePoints().distinct().count());
        final var execution = BASIC_SOURCE + "\u0007\b\r\0";
        for (final var encoding : CppExecutionEncoding.values()) {
            final var codes = new HashSet<Integer>();
            execution.codePoints().forEach(code -> {
                assertTrue(encoding.supports(code));
                assertTrue(encoding.code(code) >= 0);
                assertTrue(codes.add(encoding.code(code)));
            });
            assertEquals(100, codes.size());
            assertNotEquals(encoding.code('a'), encoding.code('b'));
            assertNotEquals(encoding.code(7), encoding.code(8));
            assertFalse(encoding.supports(0xd800));
            assertFalse(encoding.supports(-1));
            assertFalse(encoding.supports(0x110000));
        }
        assertFalse(CppExecutionEncoding.ASCII.supports(0xe9));
        assertEquals(233, CppExecutionEncoding.LATIN1.code(0xe9));
        assertEquals(0x3a9, CppExecutionEncoding.UNICODE_BMP.code(0x3a9));
        assertFalse(CppExecutionEncoding.UNICODE_BMP.supports(0x1f600));
        assertEquals(0x1f600, CppExecutionEncoding.UNICODE_SCALAR.code(0x1f600));
        assertThrows(IllegalArgumentException.class, () -> CppExecutionEncoding.UNICODE_BMP.code(0x1f600));
        assertEquals(List.of(0, 48), CppCharacterProfile.LATIN1_WCHAR32.codes("\0" + "0", false));
    }
}
