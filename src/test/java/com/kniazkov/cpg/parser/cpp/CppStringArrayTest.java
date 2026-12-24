/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppStringArrayTest {
    @Test
    void exactFixtureHasStorageUnitsAndTargetSizes() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/string-array.cpp"));
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                    final var original = parser.parse(new StringSource("string-array.cpp", source),
                        TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                    for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                        final var sum = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(graph, "f"));
                        final var left = assertInstanceOf(Sizeof.class, sum.left());
                        final var right = assertInstanceOf(Sizeof.class, sum.right());
                        final var narrow = literal(left);
                        final var wide = literal(right);
                        codes(narrow, 97, 0, 98, 0);
                        codes(wide, 120, 0);
                        assertEquals("a\0b", narrow.value());
                        assertEquals("\"a\\0b\"", CppMacroArgumentCountStatementTest.text(source, narrow));
                        if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                            assertTrue(DirectiveLifecycleChecks.targets(graph, narrow, Relation.HAS_TYPE).isEmpty());
                        } else {
                            array(graph, narrow, ComputedType.Kind.CHAR, 4);
                            array(graph, wide, ComputedType.Kind.WCHAR_T, 2);
                            size(graph, left, 4);
                            size(graph, right, 8);
                            size(graph, sum, 12);
                        }
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void literalTerminationAndSubscripts() throws Exception {
        final String source = "#define PAIR \"a\" \"\\0b\"\nint f(){ sizeof(\"abc\"); sizeof(\"\"); "
            + "sizeof(L\"\"); sizeof(PAIR); \"abc\"[3]; 3[\"abc\"]; \"a\\0b\"[1]; \"a\\0b\"[3]; "
            + "L\"x\"[1]; \"\"[0]; \"abc\"[4]; \"abc\"[0]; return 1; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var expressions = expressions(graph);
                final int[] values = {4, 1, 4, 4};
                for (int i = 0; i < values.length; i++) size(graph, expressions.get(i), values[i]);
                final var joined = literal(assertInstanceOf(Sizeof.class, expressions.get(3)));
                codes(joined, 97, 0, 98, 0);
                assertEquals(List.of("\"a\"", "\"\\0b\""), joined.parts().stream().map(p -> p.spelling()).toList());
                assertNotSame(CppFunctionMacroExpansionStatementTest.only(graph, joined.parts().getFirst(), Relation.STRING_PART_ORIGIN),
                    CppFunctionMacroExpansionStatementTest.only(graph, joined.parts().getLast(), Relation.STRING_PART_ORIGIN));
                for (int i = 4; i < 10; i++) {
                    final var node = assertInstanceOf(Subscript.class, expressions.get(i));
                    assertEquals(BigInteger.ZERO, graph.property(node, Properties.STRING_ELEMENT_CODE).orElseThrow());
                    assertTrue(graph.property(node, Properties.CONSTANT_VALUE).isEmpty());
                    assertEquals(CvQualifiers.CONST, CppCvQualifierTest.type(graph, node).qualifiers());
                }
                assertTrue(graph.property(expressions.get(10), Properties.STRING_ELEMENT_CODE).isEmpty());
                assertEquals(BigInteger.valueOf(97), graph.property(expressions.get(11), Properties.STRING_ELEMENT_CODE).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void narrowWideArrayIdentityAndSizes() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse("extern const char a[4]; extern const wchar_t w[4]; int f(){ "
                + "\"abc\"; L\"abc\"; sizeof(\"a\\n\"); sizeof(L\"a\\n\"); sizeof(\"a\"); sizeof(L\"a\"); "
                + "sizeof(L\"\\U0001F600\"); \"'\\'\\\"\"; return 1; }");
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var expressions = expressions(graph);
                final var unit = (TranslationUnit) graph.root();
                for (int i = 0; i < 2; i++) {
                    final var declared = ((Declaration) unit.declarations().get(i)).declarators().getFirst();
                    assertSame(CppCvQualifierTest.type(graph, declared), CppCvQualifierTest.type(graph, expressions.get(i)));
                    array(graph, assertInstanceOf(StringLiteral.class, expressions.get(i)),
                        i == 0 ? ComputedType.Kind.CHAR : ComputedType.Kind.WCHAR_T, 4);
                }
                final int[] sizes = {3, 12, 2, 8, 8};
                for (int i = 0; i < sizes.length; i++) size(graph, expressions.get(i + 2), sizes[i]);
                codes(literal(assertInstanceOf(Sizeof.class, expressions.get(6))), 0x1F600, 0);
                codes(assertInstanceOf(StringLiteral.class, expressions.get(7)), 39, 39, 34, 0);
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void executionMappingAndRawNumericUnitsAreDifferent() throws Exception {
        final var ascii = CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII);
        final var fallback = ascii.withFallback(new CppCharacterFallback(Map.of(0xE9, BigInteger.valueOf(65)), Map.of()));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var profile : List.of(ascii, fallback)) {
                final var original = parser.parse(new StringSource("mapping.cpp",
                    "int f(){ \"\\xE9\"; \"\\u00E9\"; \"é\"; \"\\u00EA\"; return 1; }"),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.DEFAULT.withCharacterProfile(profile)));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var literals = expressions(graph).stream().map(n -> assertInstanceOf(StringLiteral.class, n)).toList();
                    codes(literals.getFirst(), 233, 0);
                    for (int i = 1; i < 4; i++) {
                        if (profile == fallback && i < 3) {
                            codes(literals.get(i), 65, 0);
                            array(graph, literals.get(i), ComputedType.Kind.CHAR, 2);
                        } else {
                            assertTrue(literals.get(i).executionCodes().isEmpty());
                            assertTrue(DirectiveLifecycleChecks.targets(graph, literals.get(i), Relation.HAS_TYPE).isEmpty());
                        }
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
            final var bmp = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16);
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("wide.cpp",
                "int f(){ sizeof(L\"\\u00E9\"); return 1; }"), TranslationUnitOptions.DEFAULT.withCppDataModel(bmp)));
            final var size = assertInstanceOf(Sizeof.class, expressions(graph).getFirst());
            codes(literal(size), 233, 0);
            array(graph, literal(size), ComputedType.Kind.WCHAR_T, 2);
            assertTrue(graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty()); // Custom size_t is not selected.
        }
    }

    @Test
    void selectedConstantsAndRepeatedTypingPreserveCanonicalLiteralEvidence() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .analysis(com.kniazkov.cpg.analysis.AnalysisResult.CONSTANTS).build();
        try (var parser = new Parser(configuration);
             var workers = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            final var original = DirectiveLifecycleChecks.roundTrip(parser.parse("int f(){ sizeof(\"x\"); \"x\"[1]; return 1; }"));
            final var graph = com.kniazkov.cpg.analysis.GraphPassGroup.run(original,
                List.of(new com.kniazkov.cpg.analysis.ExpressionTypePass()), workers);
            final var uses = expressions(graph);
            size(graph, uses.getFirst(), 2);
            assertEquals(BigInteger.ZERO, graph.property(uses.getLast(), Properties.STRING_ELEMENT_CODE).orElseThrow());
            final var first = literal(assertInstanceOf(Sizeof.class, uses.getFirst()));
            final var second = assertInstanceOf(StringLiteral.class, assertInstanceOf(Subscript.class, uses.getLast()).left());
            assertSame(CppCvQualifierTest.type(graph, first), CppCvQualifierTest.type(graph, second));
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, first, Relation.HAS_TYPE).size());
        }
        final var historical = new StringLiteral(null, "abc", false);
        assertTrue(historical.executionCodes().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> historical.withExecutionCodes(List.of(BigInteger.ZERO)));
        assertThrows(IllegalArgumentException.class, () -> historical.withExecutionCodes(
            List.of(BigInteger.ONE, BigInteger.ONE, BigInteger.ONE, BigInteger.ONE)));
    }

    private static List<Expression> expressions(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().getFirst().body().statements().stream()
            .filter(ExpressionStatement.class::isInstance).map(n -> ((ExpressionStatement) n).expression().orElseThrow()).toList();
    }
    private static StringLiteral literal(final Sizeof size) {
        return assertInstanceOf(StringLiteral.class, assertInstanceOf(Grouping.class, size.expression().orElseThrow()).expression());
    }
    private static void codes(final StringLiteral literal, final int... units) {
        assertEquals(Arrays.stream(units).mapToObj(BigInteger::valueOf).toList(), literal.executionCodes().orElseThrow());
    }
    private static void size(final Graph graph, final Node node, final int expected) {
        assertEquals(BigInteger.valueOf(expected), graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
    }
    static void array(final Graph graph, final StringLiteral literal, final ComputedType.Kind kind, final int bound) {
        final var array = CppCvQualifierTest.type(graph, literal);
        assertEquals(ComputedType.Kind.ARRAY, array.kind());
        assertEquals(BigInteger.valueOf(bound), array.arrayBound().orElseThrow());
        final var element = CppCvQualifierTest.element(graph, array);
        assertEquals(kind, element.kind());
        assertEquals(CvQualifiers.CONST, element.qualifiers());
        final var unqualified = assertInstanceOf(ComputedType.class,
            DirectiveLifecycleChecks.targets(graph, array, Relation.TYPE_UNQUALIFIED).getFirst());
        assertEquals(array.arrayBound(), unqualified.arrayBound());
        assertEquals(CvQualifiers.NONE, CppCvQualifierTest.element(graph, unqualified).qualifiers());
    }
}
