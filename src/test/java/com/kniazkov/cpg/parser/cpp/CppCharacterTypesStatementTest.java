/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.CppIntegralType.Signedness;
import com.kniazkov.cpg.coverage.Statement;
import java.math.BigInteger;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.1/1", title = "Character Types", missing = {
    "Parse character literals and all three written char declarations and prove assignment preserves the literal value.",
    "Evaluate the corpus sizeof comparisons and verify alignment and object representation of the three types."
})
class CppCharacterTypesStatementTest {

    @Test
    void t1BasicCodesFitPlainCharForBothImplementationDefinedSigns() {
        for (final boolean signed : List.of(true, false)) {
            final var model = CppTargetDataModel.DEFAULT.withPlainCharSigned(signed);
            final var layout = CppIntegralType.CHAR.layout(model).orElseThrow();
            assertSame(CppIntegralType.CHAR, layout.type());
            assertSame(signed ? Signedness.SIGNED : Signedness.UNSIGNED, layout.signedness());
            final var encoding = model.characterProfile().narrow();
            assertEquals(65, encoding.code('A'));
            // Every basic ASCII code fits char, independently of its sign.
            for (int code = 0; code < 128; ++code) {
                assertTrue(layout.contains(BigInteger.valueOf(encoding.code(code))));
            }
            assertEquals(signed ? BigInteger.valueOf(-128) : BigInteger.ZERO, layout.minimum());
            assertEquals(BigInteger.valueOf(signed ? 127 : 255), layout.maximum());
        }
    }

    @Test
    void t2PlainSignedAndUnsignedCharAreDistinctWithEqualStorageWidth() {
        assertEquals(3, Set.of(CppIntegralType.CHAR, CppIntegralType.SIGNED_CHAR,
            CppIntegralType.UNSIGNED_CHAR).size());
        for (final var target : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64,
            new CppTargetDataModel(16, 16, 32, 64, 64, true))) {
            for (final boolean signed : List.of(true, false)) {
                final var model = target.withPlainCharSigned(signed);
                final var plain = CppIntegralType.CHAR.layout(model).orElseThrow();
                final var positive = CppIntegralType.UNSIGNED_CHAR.layout(model).orElseThrow();
                final var negative = CppIntegralType.SIGNED_CHAR.layout(model).orElseThrow();
                assertEquals(model.charBits(), plain.bits());
                assertEquals(plain.bits(), positive.bits());
                assertEquals(plain.bits(), negative.bits());
                assertNotEquals(plain.type(), positive.type());
                assertNotEquals(plain.type(), negative.type());
                assertEquals(signed ? negative.minimum() : positive.minimum(), plain.minimum());
                assertEquals(signed ? negative.maximum() : positive.maximum(), plain.maximum());
                assertEquals(BigInteger.ONE.shiftLeft(model.charBits()),
                    positive.maximum().subtract(positive.minimum()).add(BigInteger.ONE));
            }
        }
    }
}
