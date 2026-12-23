/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.CppIntegralType.Rank;
import com.kniazkov.cpg.analysis.CppIntegralType.Signedness;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.StringSource;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.1/2", title = "Signed Integer Types", missing = {
    "Parse the written signed char, short int, int and long int specifier combinations and resolve their distinct types.",
    "Check the corpus sizeof expressions and implementation-defined sizes through ordinary-language syntax and semantics."
})
class CppSignedIntegerTypesStatementTest {

    @Test
    void t1SignedRanksWidthsAndLimitsAreIndependent() {
        final var types = List.of(CppIntegralType.SIGNED_CHAR, CppIntegralType.SHORT,
            CppIntegralType.INT, CppIntegralType.LONG);
        final var ranks = List.of(Rank.CHAR, Rank.SHORT, Rank.INT, Rank.LONG);
        for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
            final int[] widths = {8, 16, 32, model.longBits()};
            final String[] minima = {"-128", "-32768", "-2147483648",
                model.longBits() == 32 ? "-2147483648" : "-9223372036854775808"};
            final String[] maxima = {"127", "32767", "2147483647",
                model.longBits() == 32 ? "2147483647" : "9223372036854775807"};
            for (int index = 0; index < types.size(); ++index) {
                final var type = types.get(index);
                final var layout = type.layout(model).orElseThrow();
                assertSame(type, layout.type());
                assertSame(ranks.get(index), type.rank().orElseThrow());
                assertEquals(index + 1, type.rank().orElseThrow().order());
                assertSame(Signedness.SIGNED, type.signedness().orElseThrow());
                assertEquals(widths[index], layout.bits());
                assertEquals(new BigInteger(minima[index]), layout.minimum());
                assertEquals(new BigInteger(maxima[index]), layout.maximum());
                assertTrue(layout.contains(layout.minimum()));
                assertTrue(layout.contains(layout.maximum()));
                assertFalse(layout.contains(layout.minimum().subtract(BigInteger.ONE)));
                assertFalse(layout.contains(layout.maximum().add(BigInteger.ONE)));
                if (index > 0) {
                    assertTrue(types.get(index - 1).layout(model).orElseThrow().bits() <= layout.bits());
                }
            }
        }
        // ILP32 has equal int and long widths, not equal types or ranks.
        assertEquals(CppIntegralType.INT.layout(CppTargetDataModel.ILP32).orElseThrow().bits(),
            CppIntegralType.LONG.layout(CppTargetDataModel.ILP32).orElseThrow().bits());
        assertNotEquals(CppIntegralType.INT, CppIntegralType.LONG);
        assertNotEquals(CppIntegralType.INT.rank(), CppIntegralType.LONG.rank());
        final var equalWidths = new CppTargetDataModel(8, 32, 32, 32, 32, true);
        final var sameSize = List.of(CppIntegralType.SHORT, CppIntegralType.INT, CppIntegralType.LONG);
        assertEquals(List.of(32, 32, 32),
            sameSize.stream().map(type -> type.layout(equalWidths).orElseThrow().bits()).toList());
        assertEquals(3, Set.copyOf(sameSize).size());
        assertEquals(List.of(Rank.SHORT, Rank.INT, Rank.LONG),
            sameSize.stream().map(type -> type.rank().orElseThrow()).toList());
    }

    @Test
    void t2PlainIntFollowsTheSelectedTargetRatherThanHost() throws Exception {
        final var text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/contracts/IntegralProfile.cpp"));
        assertEquals("int f() { return 12; }\n", text);
        final var custom = new CppTargetDataModel(8, 16, 16, 32, 32, false);
        // A 16-bit int is an admissible profile and makes accidental JVM-sized inference observable.
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, custom)) {
                final var graph = parser.parse(new StringSource("IntegralProfile.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                final var literal = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).findFirst().orElseThrow();
                assertEquals(12, literal.value());
                assertEquals(CppIntegralType.INT, CppIntegralType.forNode(graph, literal).orElseThrow());
                final var layout = CppIntegralType.layoutForNode(graph, literal).orElseThrow();
                assertEquals(model.intBits(), layout.bits());
                assertEquals(new BigInteger(model.intBits() == 16 ? "32767" : "2147483647"), layout.maximum());
                assertTrue(layout.contains(BigInteger.valueOf(12)));
            }
        }
    }
}
