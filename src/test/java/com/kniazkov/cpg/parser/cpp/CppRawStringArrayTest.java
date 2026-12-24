/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.CharacterCodes;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringLiteralPart;
import com.kniazkov.cpg.tree.StringPartCodes;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppRawStringArrayTest {
    @Test
    void exactFixtureProvesArraySizesWithoutAReplacementProjection() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/raw-string-array.cpp"));
        assertEquals("int f() { return sizeof(L\"\\x110000\") + sizeof(L\"\\xD800\"); }\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.LP64, CppTargetDataModel.ILP32)) {
                final var original = parser.parse(new StringSource("raw.cpp", source),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var sum = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(graph, "f"));
                    final var left = assertInstanceOf(Sizeof.class, sum.left());
                    final var right = assertInstanceOf(Sizeof.class, sum.right());
                    final var one = literal(left);
                    final var two = literal(right);
                    raw(one, 0x110000);
                    raw(two, 0xd800);
                    assertEquals("L\"\\x110000\"", CppMacroArgumentCountStatementTest.text(source, one));
                    assertEquals("L\"\\xD800\"", CppMacroArgumentCountStatementTest.text(source, two));
                    CppStringArrayTest.array(graph, one, ComputedType.Kind.WCHAR_T, 2);
                    assertSame(CppCvQualifierTest.type(graph, one), CppCvQualifierTest.type(graph, two));
                    size(graph, left, 8);
                    size(graph, right, 8);
                    size(graph, sum, 16);
                    assertTrue(graph.incoming(one, Relation.CFG_EVALUATES).isEmpty());
                    assertTrue(graph.incoming(one, Relation.DFG_READ).isEmpty());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    // Detached semantic-node IDs may be reassigned on reload; literal evidence is exact.
                    final var restored = DirectiveLifecycleChecks.roundTrip(graph);
                    final var restoredSum = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(restored, "f"));
                    assertEquals(one.properties(), literal(assertInstanceOf(Sizeof.class, restoredSum.left())).properties());
                    assertEquals(two.properties(), literal(assertInstanceOf(Sizeof.class, restoredSum.right())).properties());
                }
            }
        }
    }

    @Test
    void rawPartsAndKnownEmptyUnitsSurviveMacroAndNodeReplacement() throws Exception {
        final String source = "#define PART L\"\\xD800\" L\"A\" L\"\" L\"\\x110000\"\n"
            + "int f(){ sizeof(PART); L\"\\x110000\"[0]; L\"\\xD800\"[1]; 0[L\"\\xD800\"]; return 1; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("parts.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var root = (TranslationUnit) graph.root();
                final var uses = root.functions().getFirst().body().statements();
                final var size = assertInstanceOf(Sizeof.class, ((ExpressionStatement) uses.getFirst()).expression().orElseThrow());
                final var joined = literal(size);
                assertTrue(joined.decodedValue().isEmpty());
                assertThrows(IllegalStateException.class, joined::value);
                assertEquals(codes(0xd800, 65, 0x110000, 0), joined.executionCodes().orElseThrow());
                size(graph, size, 16);
                assertEquals("PART", CppMacroArgumentCountStatementTest.text(source, joined));
                final var parts = joined.parts();
                assertEquals(4, parts.size());
                assertEquals(List.of(codes(0xd800), codes(65), List.of(), codes(0x110000)),
                    parts.stream().map(part -> part.executionCodes().orElseThrow()).toList());
                assertEquals(List.of("L\"\\xD800\"", "L\"A\"", "L\"\"", "L\"\\x110000\""),
                    parts.stream().map(StringLiteralPart::spelling).toList());
                assertTrue(parts.getFirst().decodedValue().isEmpty());
                assertThrows(IllegalStateException.class, parts.getFirst()::value);
                assertEquals("A", parts.get(1).value());
                assertEquals("", parts.get(2).value());
                assertTrue(parts.getLast().decodedValue().isEmpty());
                final var origins = parts.stream().map(part -> CppFunctionMacroExpansionStatementTest.only(graph, part,
                    Relation.STRING_PART_ORIGIN)).toList();
                assertEquals(4, origins.stream().distinct().count());
                final var replacement = joined.withExecutionCodes(joined.executionCodes().orElseThrow());
                final var changed = assertInstanceOf(TranslationUnit.class,
                    com.kniazkov.cpg.algorithms.NodeReplacer.replace(root, Map.of(joined, replacement)).orElseThrow());
                assertSame(replacement, literal(assertInstanceOf(Sizeof.class, ((ExpressionStatement) changed.functions().getFirst()
                    .body().statements().getFirst()).expression().orElseThrow())));
                for (int i = 1; i <= 3; i++) {
                    final var use = ((ExpressionStatement) uses.get(i)).expression().orElseThrow();
                    assertEquals(BigInteger.valueOf(i == 1 ? 0x110000 : i == 2 ? 0 : 0xd800),
                        graph.property(use, Properties.STRING_ELEMENT_CODE).orElseThrow());
                    assertTrue(graph.property(use, Properties.CONSTANT_VALUE).isEmpty());
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void targetDomainUcnValidityAndBoundedRecoveryAreIndependent() throws Exception {
        final String source = "int overflow(){return L\"\\x80000000\";} "
            + "int huge(){return L\"\\x100000000\";} "
            + "int invalidUcn(){return L\"\\uD800\";} int invalidScalar(){return L\"\\U00110000\";} "
            + "int surround(){return L\"\\x110000\" L\"\\x\" L\"A\";} int tail(){return 4;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("bad.cpp", source)));
            assertEquals(5, DiagnosticCollector.collect(graph).size());
            CppEscapeSequencesStatementTest.assertError(graph, source, "overflow", "\\x80000000", "\\x80000000", "numericEscapeOutOfRange");
            CppEscapeSequencesStatementTest.assertError(graph, source, "huge", "\\x100000000", "\\x100000000", "numericEscapeOutOfRange");
            assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, "invalidUcn"));
            assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, "invalidScalar"));
            final var surround = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, "surround"));
            final var recovered = assertInstanceOf(StringLiteral.class, surround.children("recoveredArgument").getFirst());
            raw(recovered, 0x110000);
            assertTrue(DirectiveLifecycleChecks.targets(graph, recovered, Relation.HAS_TYPE).isEmpty());
            assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());

            final var bmp = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16);
            final var limited = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("bmp.cpp",
                "int f(){ L\"\\xD800\"; L\"\\x110000\"; L\"\\xD800\" L\"\\U0001F600\"; return 4; }"),
                TranslationUnitOptions.DEFAULT.withCppDataModel(bmp)));
            final var uses = ((TranslationUnit) limited.root()).functions().getFirst().body().statements();
            final var first = assertInstanceOf(StringLiteral.class, ((ExpressionStatement) uses.getFirst()).expression().orElseThrow());
            raw(first, 0xd800);
            assertEquals(1, DiagnosticCollector.collect(limited).size());
            final var mixed = assertInstanceOf(StringLiteral.class, ((ExpressionStatement) uses.get(2)).expression().orElseThrow());
            assertTrue(mixed.decodedValue().isEmpty());
            assertTrue(mixed.executionCodes().isEmpty());
            assertEquals(codes(0xd800), mixed.parts().getFirst().executionCodes().orElseThrow());
            assertTrue(mixed.parts().getLast().executionCodes().isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(limited, mixed, Relation.HAS_TYPE).isEmpty());

            final var unsigned = CppTargetDataModel.DEFAULT.withCharacterProfile(new CppCharacterProfile(
                CppExecutionEncoding.LATIN1, CppExecutionEncoding.UNICODE_SCALAR, CppIntegralType.UNSIGNED_INT));
            final var wide = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("unsigned.cpp",
                "int f(){return L\"\\xFFFFFFFF\";}"), TranslationUnitOptions.DEFAULT.withCppDataModel(unsigned)));
            final var value = assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(wide, "f"));
            raw(value, 0xffffffffL);
            CppStringArrayTest.array(wide, value, ComputedType.Kind.WCHAR_T, 2);
            assertTrue(DiagnosticCollector.collect(wide).isEmpty());
        }
    }

    @Test
    void historicalProjectionAndExplicitAbsenceAreNotInterchangeable() throws Exception {
        final var historical = StringLiteral.TYPE.builder();
        assertTrue(historical.setProperty(StringLiteral.STRING_VALUE, "abc"));
        assertTrue(historical.setProperty(StringLiteral.WIDE, false));
        assertEquals("abc", assertInstanceOf(StringLiteral.class, historical.create()).value());
        final var malformed = StringLiteral.TYPE.builder();
        assertTrue(malformed.setProperty(StringLiteral.WIDE, true));
        assertFalse(malformed.valid());
        assertTrue(malformed.setProperty(Properties.STRING_TEXT_UNAVAILABLE, true));
        assertFalse(malformed.valid());
        assertTrue(malformed.setProperty(Properties.RAW_SPELLING, "L\"\\xD800\""));
        assertTrue(malformed.setProperty(Properties.STRING_CODES, new CharacterCodes(codes(65,0))));
        assertFalse(malformed.valid());
        assertTrue(malformed.setProperty(Properties.STRING_CODES, new CharacterCodes(codes(0xd800,0))));
        assertTrue(malformed.valid());
        raw(assertInstanceOf(StringLiteral.class, malformed.create()), 0xd800);
        assertTrue(malformed.setProperty(StringLiteral.STRING_VALUE, ""));
        assertFalse(malformed.valid());
        assertThrows(IllegalArgumentException.class, () -> new StringPartCodes(codes(-1)));

        try (var parser = new Parser(Language.CPP03)) {
            final var old = parser.parse("asm(\"A\" \"B\");");
            final var json = GraphSerializer.serialize(old);
            assertEquals(json, GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(json)));
            assertFalse(json.contains("stringPartCodes"));
            final var graph = parser.parse("int f(){return L\"\\xD800\";}");
            final var rawJson = GraphSerializer.serialize(graph);
            assertTrue(rawJson.contains("stringTextUnavailable"));
            final var malformedJson = rawJson.replace("stringTextUnavailable", "stringTextUnavailableBogus");
            assertThrows(IllegalArgumentException.class, () -> GraphDeserializer.deserializeOrThrow(malformedJson));
            final var restored = GraphDeserializer.deserializeOrThrow(rawJson);
            final var restoredLiteral = assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(restored, "f"));
            raw(restoredLiteral, 0xd800);
            assertEquals("L\"\\xD800\"", restoredLiteral.spelling().orElseThrow());
        }
    }

    private static List<BigInteger> codes(final long... values) {
        return java.util.Arrays.stream(values).mapToObj(BigInteger::valueOf).toList();
    }
    private static void raw(final StringLiteral literal, final long value) {
        assertEquals(codes(value,0), literal.executionCodes().orElseThrow());
        assertTrue(literal.decodedValue().isEmpty());
        assertTrue(literal.property(Properties.STRING_TEXT_UNAVAILABLE).orElseThrow());
        assertThrows(IllegalStateException.class, literal::value);
    }
    private static StringLiteral literal(final Sizeof size) {
        return assertInstanceOf(StringLiteral.class, assertInstanceOf(Grouping.class, size.expression().orElseThrow()).expression());
    }
    private static void size(final Graph graph, final Node node, final int expected) {
        assertEquals(BigInteger.valueOf(expected), graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
    }
}
