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
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.1/3", title = "Unsigned Integer Types", missing = {
    "Parse and resolve each written unsigned type specifier combination and corpus sizeof expression.",
    "Check corresponding object alignment and object/value representations through the language and ABI model."
})
class CppUnsignedIntegerTypesStatementTest {

    @Test
    void t1EverySignedTypeHasADistinctEqualWidthPartner() {
        final var signed = List.of(CppIntegralType.SIGNED_CHAR, CppIntegralType.SHORT,
            CppIntegralType.INT, CppIntegralType.LONG);
        final var unsigned = List.of(CppIntegralType.UNSIGNED_CHAR, CppIntegralType.UNSIGNED_SHORT,
            CppIntegralType.UNSIGNED_INT, CppIntegralType.UNSIGNED_LONG);
        // Plain char's implementation-defined sign cannot affect either explicit counterpart.
        final var alternative = new CppTargetDataModel(8, 16, 32, 64, 64, false);
        for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, alternative)) {
            for (int index = 0; index < signed.size(); ++index) {
                final var left = signed.get(index);
                final var right = unsigned.get(index);
                assertNotEquals(left, right);
                assertSame(right, left.counterpart().orElseThrow());
                assertSame(left, right.counterpart().orElseThrow());
                assertEquals(left.rank(), right.rank());
                assertSame(Signedness.SIGNED, left.signedness().orElseThrow());
                assertSame(Signedness.UNSIGNED, right.signedness().orElseThrow());
                assertEquals(left.layout(model).orElseThrow().bits(), right.layout(model).orElseThrow().bits());
            }
        }
    }

    @Test
    void t2UnsignedRangeContainsEveryNonnegativeSignedValue() {
        final var unsigned = List.of(CppIntegralType.UNSIGNED_CHAR, CppIntegralType.UNSIGNED_SHORT,
            CppIntegralType.UNSIGNED_INT, CppIntegralType.UNSIGNED_LONG);
        for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
            final String[] maxima = {"255", "65535", "4294967295",
                model.longBits() == 32 ? "4294967295" : "18446744073709551615"};
            for (int index = 0; index < unsigned.size(); ++index) {
                final var type = unsigned.get(index);
                final var layout = type.layout(model).orElseThrow();
                final var partner = type.counterpart().orElseThrow().layout(model).orElseThrow();
                assertEquals(BigInteger.ZERO, layout.minimum());
                assertEquals(new BigInteger(maxima[index]), layout.maximum());
                assertTrue(layout.contains(BigInteger.ZERO));
                assertTrue(layout.contains(partner.maximum()));
                assertTrue(layout.contains(layout.maximum()));
                assertFalse(layout.contains(BigInteger.ONE.negate()));
                assertFalse(layout.contains(layout.maximum().add(BigInteger.ONE)));
            }
        }
    }
}
