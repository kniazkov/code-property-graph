/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.LessThan;
import com.kniazkov.cpg.tree.StringSource;
import java.math.BigInteger;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.1/7", title = "Integral Types", missing = {
    "Resolve all written integral types, character types and enumeration declarations through ordinary-language grammar.",
    "Check the corpus value expression and binary representation semantics for all integral types, including alternative implementation-defined sign representations."
})
class CppIntegralTypesStatementTest {

    @Test
    void t1BoolCharacterAndExplicitIntegerCategoriesAreIntegralButEnumerationIsNot() {
        final var expected = EnumSet.of(CppIntegralType.SIGNED_CHAR, CppIntegralType.UNSIGNED_CHAR,
            CppIntegralType.SHORT, CppIntegralType.UNSIGNED_SHORT, CppIntegralType.INT,
            CppIntegralType.UNSIGNED_INT, CppIntegralType.LONG, CppIntegralType.UNSIGNED_LONG,
            CppIntegralType.BOOL, CppIntegralType.CHAR, CppIntegralType.WCHAR_T);
        assertEquals(11, expected.size());
        for (final var type : CppIntegralType.values()) {
            assertEquals(expected.contains(type), type.isIntegral());
        }
        // The character profile supplies char and wchar_t layouts, but not an
        // unconfigured bool or enumeration storage representation.
        for (final var type : List.of(CppIntegralType.BOOL, CppIntegralType.CHAR,
            CppIntegralType.WCHAR_T, CppIntegralType.ENUMERATION)) {
            assertTrue(type.counterpart().isEmpty());
        }
        assertTrue(CppIntegralType.BOOL.layout(CppTargetDataModel.DEFAULT).isEmpty());
        assertTrue(CppIntegralType.ENUMERATION.layout(CppTargetDataModel.DEFAULT).isEmpty());
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("bool f(int x) { return x < 1; }\n"));
            final var comparison = graph.treeNodes().stream().filter(LessThan.class::isInstance)
                .findFirst().orElseThrow();
            assertSame(CppIntegralType.BOOL, CppIntegralType.forNode(graph, comparison).orElseThrow());
            assertTrue(CppIntegralType.INT.isIntegral());
            assertTrue(CppIntegralType.BOOL.isIntegral());
        }
    }

    @Test
    void t2ProjectProfileUsesBinaryRangesAndTwosComplementSignedBounds() {
        for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
            for (final var type : CppIntegralType.values()) {
                final var optional = type.layout(model);
                if (optional.isEmpty()) {
                    continue;
                }
                final var layout = optional.orElseThrow();
                // Exactly two to the power of the width representable values.
                assertEquals(BigInteger.ONE.shiftLeft(layout.bits()),
                    layout.maximum().subtract(layout.minimum()).add(BigInteger.ONE));
                if (layout.minimum().signum() < 0) {
                    assertEquals(layout.maximum().add(BigInteger.ONE), layout.minimum().negate());
                }
            }
        }
    }
}
