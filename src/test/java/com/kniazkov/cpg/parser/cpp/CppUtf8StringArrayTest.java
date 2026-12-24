/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppUtf8StringArrayTest {
    @Test
    void exactIssueFixtureAndMixedUnitProfiles() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/utf8-string-array.cpp"));
        assertEquals("int f() { return sizeof(\"\\u00E9\") + sizeof(\"a\\0\" \"b\"); }\n", source);
        for (final var base : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
            final var utf8 = base.withNarrowStringEncoding(CppNarrowStringEncoding.UTF8);
            try (var parser = new Parser(Language.CPP03)) {
                final var input = new StringSource("utf8.cpp", source);
                final var original = parser.parseProjectUnits(List.of(
                    new Parser.ProjectInput(input, TranslationUnitOptions.DEFAULT.withCppDataModel(base)),
                    new Parser.ProjectInput(input, TranslationUnitOptions.DEFAULT.withCppDataModel(utf8))));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var units = assertInstanceOf(Project.class, graph.root()).translationUnits();
                    ComputedType commonArray = null;
                    for (int i = 0; i < 2; i++) {
                        assertEquals(i == 0 ? base : utf8, CppTargetModels.forUnit(graph, units.get(i)));
                        final var sum = assertInstanceOf(Addition.class, ((com.kniazkov.cpg.tree.Return) units.get(i)
                            .functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
                        final var left = assertInstanceOf(Sizeof.class, sum.left());
                        final var right = assertInstanceOf(Sizeof.class, sum.right());
                        final var scalar = literal(left);
                        final var joined = literal(right);
                        if (i == 0) codes(scalar, 233, 0); else codes(scalar, 195, 169, 0);
                        codes(joined, 97, 0, 98, 0);
                        assertEquals("é", scalar.value());
                        assertEquals("\"\\u00E9\"", CppMacroArgumentCountStatementTest.text(source, scalar));
                        CppStringArrayTest.array(graph, scalar, ComputedType.Kind.CHAR, i == 0 ? 2 : 3);
                        CppStringArrayTest.array(graph, joined, ComputedType.Kind.CHAR, 4);
                        final var joinedType = CppCvQualifierTest.type(graph, joined);
                        if (commonArray == null) commonArray = joinedType; else assertSame(commonArray, joinedType);
                        size(graph, left, i == 0 ? 2 : 3);
                        size(graph, right, 4);
                        size(graph, sum, i == 0 ? 6 : 7);
                        assertTrue(graph.incoming(scalar, Relation.CFG_EVALUATES).isEmpty());
                        assertTrue(graph.incoming(scalar, Relation.DFG_READ).isEmpty());
                        assertEquals(i == 1, graph.property(units.get(i), Properties.CPP_NARROW_STRING_ENCODING).isPresent());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void rawUnitsQuotesMacroConcatenationAndEveryUtf8Length() throws Exception {
        final String source = "#define PART \"\\u00E9\" \"\\0b\"\n"
            + "int f(){ \"\\xFF\"; \"\\u00E9\"; \"é\"; \"\\u20AC\"; \"\\U0001F600\"; PART; \"\"; "
            + "L\"\\u00E9\"; \"'\\'\\\"\"; \"\\n\"; \"\\u00E9\"[1]; '\\u00E9'; return 0; }";
        final var utf8 = CppTargetDataModel.DEFAULT.withNarrowStringEncoding(CppNarrowStringEncoding.UTF8);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("bytes.cpp", source), TranslationUnitOptions.DEFAULT.withCppDataModel(utf8));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var uses = unit.functions().getFirst().body().statements().stream().filter(ExpressionStatement.class::isInstance)
                    .map(n -> ((ExpressionStatement) n).expression().orElseThrow()).toList();
                final int[][] expected = {{255,0},{195,169,0},{195,169,0},{226,130,172,0},{240,159,152,128,0},
                    {195,169,0,98,0},{0},{233,0},{39,39,34,0},{10,0}};
                for (int i = 0; i < expected.length; i++) {
                    final var string = assertInstanceOf(StringLiteral.class, uses.get(i));
                    codes(string, expected[i]);
                    CppStringArrayTest.array(graph, string, i == 7 ? ComputedType.Kind.WCHAR_T : ComputedType.Kind.CHAR, expected[i].length);
                }
                final var joined = (StringLiteral) uses.get(5);
                assertEquals(List.of("\"\\u00E9\"", "\"\\0b\""), joined.parts().stream().map(p -> p.spelling()).toList());
                assertNotSame(CppFunctionMacroExpansionStatementTest.only(graph, joined.parts().getFirst(), Relation.STRING_PART_ORIGIN),
                    CppFunctionMacroExpansionStatementTest.only(graph, joined.parts().getLast(), Relation.STRING_PART_ORIGIN));
                assertEquals("PART", CppMacroArgumentCountStatementTest.text(source, joined));
                assertEquals(BigInteger.valueOf(169), graph.property(uses.get(10), Properties.STRING_ELEMENT_CODE).orElseThrow());
                final var character = assertInstanceOf(CharacterLiteral.class, uses.get(11));
                assertEquals(BigInteger.valueOf(-23), character.exactValue()); // Same signed-char Latin-1 result.
                final var replacement = joined.withExecutionCodes(joined.executionCodes().orElseThrow());
                final var changed = assertInstanceOf(TranslationUnit.class,
                    com.kniazkov.cpg.algorithms.NodeReplacer.replace(unit, Map.of(joined, replacement)).orElseThrow());
                assertSame(replacement, ((ExpressionStatement) changed.functions().getFirst().body().statements().get(5))
                    .expression().orElseThrow());
                assertEquals(joined.executionCodes(), replacement.executionCodes());
                assertEquals(joined.parts(), replacement.parts());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void explicitStringProfileDoesNotChangeCharacterOrPreprocessorMappingAndUnknownRemainsUnknown() throws Exception {
        final var ascii = CppTargetDataModel.DEFAULT.withCharacterProfile(
            CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII));
        final String source = "#define STR(x) #x\n#if '\\xff' == 255\n"
            + "int f(){ STR(\\u03B1); \"\\u03B1\"; '\\u03B1'; return 1; }\n#endif";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(ascii, ascii.withNarrowStringEncoding(CppNarrowStringEncoding.UTF8))) {
                final var original = parser.parse(new StringSource("profile.cpp", source),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var strings = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                        .map(StringLiteral.class::cast).toList();
                    assertEquals(2, strings.size());
                    for (final var string : strings) {
                        assertEquals("α", string.value());
                        if (model == ascii) {
                            assertTrue(string.executionCodes().isEmpty());
                            assertTrue(DirectiveLifecycleChecks.targets(graph, string, Relation.HAS_TYPE).isEmpty());
                        } else {
                            codes(string, 206, 177, 0);
                            CppStringArrayTest.array(graph, string, ComputedType.Kind.CHAR, 3);
                        }
                    }
                    assertEquals(1, DiagnosticCollector.collect(graph).size());
                }
            }
        }
        // UTF-8 does not relax the existing size_t restrictions for a custom char profile.
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("custom.cpp",
                "int f(){ return sizeof(\"\\u00E9\"); }"), TranslationUnitOptions.DEFAULT.withCppDataModel(
                    ascii.withNarrowStringEncoding(CppNarrowStringEncoding.UTF8))));
            final var size = assertInstanceOf(Sizeof.class, DirectiveLifecycleChecks.expression(graph, "f"));
            codes(literal(size), 195, 169, 0);
            assertTrue(graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, size, Relation.HAS_TYPE).isEmpty());
        }
        assertThrows(IllegalArgumentException.class, () -> new CppTargetDataModel(16,16,32,64,64,true)
            .withNarrowStringEncoding(CppNarrowStringEncoding.UTF8));
    }

    private static StringLiteral literal(final Sizeof size) {
        return assertInstanceOf(StringLiteral.class, assertInstanceOf(Grouping.class, size.expression().orElseThrow()).expression());
    }
    private static void codes(final StringLiteral string, final int... units) {
        assertEquals(Arrays.stream(units).mapToObj(BigInteger::valueOf).toList(), string.executionCodes().orElseThrow());
    }
    private static void size(final Graph graph, final Node node, final int expected) {
        assertEquals(BigInteger.valueOf(expected), graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
    }
}
