/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.2/5", title = "Universal Character Names in Character Literals")
class CppCharacterUcnStatementTest {
    @Test
    void rawExtendedSourceAndUcnUseSameExecutionCodeAndTargetSignedness() throws Exception {
        final String text = "int raw() { return 'é'; }\nint ucn() { return '\\u00E9'; }\n"
            + "int wide() { return L'\\U0001f600'; }\nint wideRaw() { return L'😀'; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.DEFAULT, CppTargetDataModel.DEFAULT.withPlainCharSigned(false))) {
                final var original = parser.parse(new StringSource("ucn.cpp", text), TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var raw = CppCharacterLiteralStatementTest.expression(graph, "raw");
                    final var ucn = CppCharacterLiteralStatementTest.expression(graph, "ucn");
                    assertEquals("é", raw.decoded());
                    assertEquals(raw.decoded(), ucn.decoded());
                    assertEquals("'é'", raw.spelling());
                    assertEquals("'\\u00E9'", ucn.spelling());
                    final var value = BigInteger.valueOf(model.plainCharSigned() ? -23 : 233);
                    final var type = CppCharacterLiteralStatementTest.check(graph, raw, CppIntegralType.CHAR, model, value);
                    assertSame(type, CppCharacterLiteralStatementTest.check(graph, ucn, CppIntegralType.CHAR, model, value));
                    for (final String name : List.of("wide", "wideRaw")) {
                        final var wide = CppCharacterLiteralStatementTest.expression(graph, name);
                        assertEquals(1, wide.characterCount());
                        assertEquals("😀", wide.decoded());
                        CppCharacterLiteralStatementTest.check(graph, wide, CppIntegralType.WCHAR_T, model, BigInteger.valueOf(0x1f600));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void absentEncodingAndInvalidUcnProduceNoInventedValueOrType() throws Exception {
        final var model = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16
            .withNarrow(CppExecutionEncoding.ASCII));
        final String text = "#define BAD '\\u00E9'\nint narrow() { return BAD; }\n"
            + "int raw() { return 'é'; }\nint wide() { return L'\\U0001f600'; }\n"
            + "int invalid() { return '\\u0041'; }\nint tail() { return 4; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("unrepresentable.cpp", text),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertEquals(4, DiagnosticCollector.collect(graph).size());
                for (final var name : List.of("narrow", "raw", "wide", "invalid")) {
                    final var error = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, name));
                    assertTrue(graph.property(error, Properties.CHARACTER_VALUE).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                    final var report = assertInstanceOf(Diagnostic.class, CppFunctionMacroExpansionStatementTest.only(graph, error, Relation.HAS_DIAGNOSTIC));
                    assertEquals("syntax.invalidCharacterLiteral", report.code());
                    assertEquals(error.fragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
                    assertEquals(name.equals("invalid") ? "basicSource" : "unrepresentableCharacter", report.parameters().getLast());
                    final String expected = switch (name) {
                        case "narrow" -> "BAD";
                        case "raw" -> "'é'";
                        case "wide" -> "L'\\U0001f600'";
                        default -> "\\u0041";
                    };
                    assertEquals(expected, CppMacroArgumentCountStatementTest.text(text, report));
                }
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }
    @Test
    void explicitFallbackFixtureSelectsCodeWithoutChangingUnicodeTextOrDefaultRejection() throws Exception {
        final String text = java.nio.file.Files.readString(java.nio.file.Path.of(
            "src/test/resources/fixtures/cpp/03/literals/character-fallback.cpp"));
        assertEquals("int f() { log('\\u00E9'); return 0; }\n", text);
        final var ascii = CppTargetDataModel.DEFAULT.withCharacterProfile(
            CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII));
        final var mapped = ascii.withCharacterProfile(ascii.characterProfile().withFallback(
            new CppCharacterFallback(Map.of(0xe9, BigInteger.valueOf(65)), Map.of())));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(ascii, mapped, CppTargetDataModel.DEFAULT)) {
                final var original = parser.parse(new StringSource("fallback.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = assertInstanceOf(com.kniazkov.cpg.tree.TranslationUnit.class, graph.root());
                    assertEquals(model, CppTargetModels.forUnit(graph, unit));
                    final var call = assertInstanceOf(com.kniazkov.cpg.tree.NamedCall.class,
                        assertInstanceOf(com.kniazkov.cpg.tree.ExpressionStatement.class,
                            unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
                    final var argument = call.arguments().getFirst();
                    if (model == ascii) {
                        final var error = assertInstanceOf(ErrorExpression.class, argument);
                        final var report = assertInstanceOf(Diagnostic.class,
                            CppFunctionMacroExpansionStatementTest.only(graph, error, Relation.HAS_DIAGNOSTIC));
                        assertEquals("syntax.invalidCharacterLiteral", report.code());
                        assertEquals(List.of("'\\u00E9'", "unrepresentableCharacter"), report.parameters());
                        assertEquals("'\\u00E9'", CppMacroArgumentCountStatementTest.text(text, report));
                        assertTrue(graph.property(error, Properties.CHARACTER_VALUE).isEmpty());
                        assertTrue(graph.property(error, Properties.CHARACTER_CODES).isEmpty());
                        assertEquals(1, DiagnosticCollector.collect(graph).size());
                    } else {
                        final var literal = assertInstanceOf(com.kniazkov.cpg.tree.CharacterLiteral.class, argument);
                        assertEquals("é", literal.decoded());
                        assertEquals("'\\u00E9'", literal.spelling());
                        assertEquals(literal.spelling(), CppMacroArgumentCountStatementTest.text(text, literal));
                        assertEquals(List.of(BigInteger.valueOf(model == mapped ? 65 : 233)), literal.executionCodes().orElseThrow());
                        CppCharacterLiteralStatementTest.check(graph, literal, CppIntegralType.CHAR, model,
                            BigInteger.valueOf(model == mapped ? 65 : -23));
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    }
                    final var tail = assertInstanceOf(com.kniazkov.cpg.tree.Return.class,
                        unit.functions().getFirst().body().statements().getLast()).expression().orElseThrow();
                    assertEquals(0, graph.property(tail, Properties.CONSTANT_VALUE).orElseThrow());
                }
            }
        }
    }

    @Test
    void independentUnitsRetainDistinctFallbackMapsButShareCompatibleTypeIdentityAndMacroProvenance() throws Exception {
        final String text = "#define M '\\u00E9'\nint direct() { return '\\u00E9'; }\n"
            + "int generated() { return M; }\nint raw() { return 'é'; }\nint primary() { return 'A'; }\n"
            + "int multi() { return 'a\\u00E9'; }\n";
        final var mutable = new java.util.HashMap<Integer, BigInteger>();
        mutable.put(0xe9, BigInteger.ZERO);
        final var zeroPolicy = new CppCharacterFallback(mutable, Map.of());
        mutable.put(0xe9, BigInteger.valueOf(99)); // the policy is an immutable snapshot
        assertEquals(BigInteger.ZERO, zeroPolicy.narrow().get(0xe9));
        assertThrows(UnsupportedOperationException.class, () -> zeroPolicy.narrow().put(0xe9, BigInteger.ONE));
        final var ascii = CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII);
        final var models = List.of(CppTargetDataModel.DEFAULT.withCharacterProfile(ascii.withFallback(zeroPolicy)),
            CppTargetDataModel.DEFAULT.withCharacterProfile(ascii.withFallback(
                new CppCharacterFallback(Map.of(0xe9, BigInteger.valueOf(66)), Map.of()))));
        try (var parser = new Parser(Language.CPP03)) {
            final var input = models.stream().map(model -> new Parser.ProjectInput(new StringSource("same.cpp", text),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model))).toList();
            final var original = parser.parseProjectUnits(input);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var units = assertInstanceOf(com.kniazkov.cpg.tree.Project.class, graph.root()).translationUnits();
                final var types = new java.util.ArrayList<com.kniazkov.cpg.tree.ComputedType>();
                for (int i = 0; i < units.size(); i++) {
                    final var unit = units.get(i);
                    final var model = models.get(i);
                    final var code = BigInteger.valueOf(i == 0 ? 0 : 66);
                    assertEquals(model, CppTargetModels.forUnit(graph, unit));
                    final var literals = unit.functions().stream().map(fn -> assertInstanceOf(com.kniazkov.cpg.tree.CharacterLiteral.class,
                        assertInstanceOf(com.kniazkov.cpg.tree.Return.class, fn.body().statements().getFirst())
                            .expression().orElseThrow())).toList();
                    final var direct = literals.getFirst();
                    final var macro = literals.get(1);
                    final var raw = literals.get(2);
                    for (final var literal : List.of(direct, macro, raw)) {
                        assertEquals("é", literal.decoded());
                        assertEquals(List.of(code), literal.executionCodes().orElseThrow());
                        types.add(CppCharacterLiteralStatementTest.check(graph, literal, CppIntegralType.CHAR, model, code));
                    }
                    assertEquals("'\\u00E9'", direct.spelling());
                    assertEquals(direct.spelling(), macro.spelling());
                    assertEquals("'é'", raw.spelling());
                    assertEquals("M", CppMacroArgumentCountStatementTest.text(text, macro));
                    final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, macro, Relation.HAS_MACRO_EXPANSION);
                    final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                    final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                    assertEquals(macro.spelling(), CppMacroArgumentCountStatementTest.text(text, origin));
                    assertEquals(List.of(BigInteger.valueOf(65)), literals.get(3).executionCodes().orElseThrow());
                    assertEquals(BigInteger.valueOf(65), literals.get(3).exactValue());
                    final var multi = literals.getLast();
                    assertEquals(List.of(BigInteger.valueOf(97), code), multi.executionCodes().orElseThrow());
                    CppCharacterLiteralStatementTest.check(graph, multi, CppIntegralType.INT, model,
                        BigInteger.valueOf(97).shiftLeft(8).or(code));
                }
                assertEquals(1, types.stream().distinct().count()); // mapping changes value, not type representation
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void wideFallbackAndPreprocessorPolicyStayIndependentAndNumericEscapeCannotUseFallback() throws Exception {
        final var asciiBmp = CppCharacterProfile.LATIN1_WCHAR16.withNarrow(CppExecutionEncoding.ASCII);
        final var model = CppTargetDataModel.DEFAULT.withCharacterProfile(asciiBmp.withFallback(
            new CppCharacterFallback(Map.of(0xe9, BigInteger.valueOf(65)), Map.of(0x1f600, BigInteger.valueOf(60000)))));
        final String text = "#define STR(x) #x\n#if '\\u00E9' == 233 && L'\\U0001f600' == 0x1f600\n"
            + "int wide() { return L'\\U0001f600'; }\nint raw() { return L'😀'; }\n"
            + "int numeric() { return '\\xE9'; }\nint unmapped() { return '\\u00EA'; }\n"
            + "int invalid() { return '\\u0041'; }\n"
            + "const char* str() { return STR('\\u00E9'); }\nint tail() { return 4; }\n#endif\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("wide-fallback.cpp", text),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                for (final var name : List.of("wide", "raw")) {
                    final var literal = CppCharacterLiteralStatementTest.expression(graph, name);
                    assertEquals("😀", literal.decoded());
                    assertEquals(List.of(BigInteger.valueOf(60000)), literal.executionCodes().orElseThrow());
                    CppCharacterLiteralStatementTest.check(graph, literal, CppIntegralType.WCHAR_T, model, BigInteger.valueOf(60000));
                }
                // Numeric escapes denote storage units, not fallback source characters.
                final var numeric = CppCharacterLiteralStatementTest.expression(graph, "numeric");
                assertEquals("é", numeric.decoded());
                assertEquals(List.of(BigInteger.valueOf(233)), numeric.executionCodes().orElseThrow());
                CppCharacterLiteralStatementTest.check(graph, numeric, CppIntegralType.CHAR, model, BigInteger.valueOf(-23));
                assertEquals(2, DiagnosticCollector.collect(graph).size());
                final var names = List.of("unmapped", "invalid");
                final var reasons = List.of("unrepresentableCharacter", "basicSource");
                for (int i = 0; i < names.size(); i++) {
                    final var error = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, names.get(i)));
                    final var report = assertInstanceOf(Diagnostic.class,
                        CppFunctionMacroExpansionStatementTest.only(graph, error, Relation.HAS_DIAGNOSTIC));
                    assertEquals("syntax.invalidCharacterLiteral", report.code());
                    assertEquals(reasons.get(i), report.parameters().getLast());
                    assertTrue(graph.property(error, Properties.CHARACTER_CODES).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                }
                assertEquals("'\\u00E9'", assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class,
                    DirectiveLifecycleChecks.expression(graph, "str")).value());
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    @Test
    void tokenPastingAndLineFilenamePreserveTheirOwnPhaseFourContracts() throws Exception {
        final var model = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16
            .withNarrow(CppExecutionEncoding.ASCII).withFallback(new CppCharacterFallback(
                Map.of(0xe9, BigInteger.valueOf(65)), Map.of(0x1f600, BigInteger.valueOf(60000)))));
        final String text = "#define JOIN(a,b) a ## b\n#line 42 \"\\u00E9.cpp\"\n"
            + "int pasted() { return JOIN(L,'\\U0001f600'); }\nint line() { return __LINE__; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("physical.cpp", text),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var literal = CppCharacterLiteralStatementTest.expression(graph, "pasted");
                assertEquals("L'\\U0001f600'", literal.spelling());
                assertEquals("JOIN(L,'\\U0001f600')", CppMacroArgumentCountStatementTest.text(text, literal));
                assertEquals(List.of(BigInteger.valueOf(60000)), literal.executionCodes().orElseThrow());
                CppCharacterLiteralStatementTest.check(graph, literal, CppIntegralType.WCHAR_T, model, BigInteger.valueOf(60000));
                final var presumed = com.kniazkov.cpg.graph.PresumedLocations.fragment(graph, literal).orElseThrow();
                assertEquals("é.cpp", presumed.source().name());
                assertEquals(42, presumed.begin().line());
                assertEquals(43, DirectiveLifecycleChecks.value(graph, "line").value());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void invalidDuplicatePrimaryAndUnrepresentableFallbackConfigurationIsRejected() {
        for (final String invalid : List.of("U+00E9=1,U+00E9=2", "U+00E9=-1", "U+00E9=1.5",
            "U+0041=1", "U+D800=1", "U+110000=1", "U+00E9=", "U+00E9=1,", "é=1")) {
            assertThrows(IllegalArgumentException.class, () -> CppCharacterFallback.parse(invalid), invalid);
        }
        final var ascii = CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII);
        final var map = new CppCharacterFallback(Map.of(0xe9, BigInteger.valueOf(128)), Map.of());
        assertThrows(IllegalArgumentException.class, () -> CppCharacterProfile.LATIN1_WCHAR32.withFallback(map));
        assertThrows(IllegalArgumentException.class, () -> CppTargetDataModel.DEFAULT.withCharacterProfile(ascii.withFallback(map)));
        // Signed-char stricter explicit code domain rejects 128, but unsigned char can represent it.
        final var unsigned = CppTargetDataModel.DEFAULT.withPlainCharSigned(false).withCharacterProfile(ascii.withFallback(map));
        assertEquals(BigInteger.valueOf(128), unsigned.characterProfile().fallback().narrow().get(0xe9));
        final var badWide = CppCharacterProfile.LATIN1_WCHAR16.withFallback(
            new CppCharacterFallback(Map.of(), Map.of(0x1f600, BigInteger.valueOf(65536))));
        assertThrows(IllegalArgumentException.class, () -> CppTargetDataModel.DEFAULT.withCharacterProfile(badWide));
        assertEquals("U+00E9=2,U+00EA=1", CppCharacterFallback.format(CppCharacterFallback.parse("U+00EA=1,U+00E9=2")));
    }

    @Test
    void historicalCharacterNodeWithoutCodeListIsReadableAndMalformedListsAreRejected() throws Exception {
        final var source = new StringSource("legacy.cpp", "'A'");
        final var literal = new com.kniazkov.cpg.tree.CharacterLiteral(source.fragment(0, 3), "A", false, "'A'", BigInteger.valueOf(65));
        final var graph = com.kniazkov.cpg.graph.Graph.builder().setRoot(literal).create();
        final var restored = assertInstanceOf(com.kniazkov.cpg.tree.CharacterLiteral.class, DirectiveLifecycleChecks.roundTrip(graph).root());
        assertEquals(BigInteger.valueOf(65), restored.exactValue());
        assertTrue(restored.executionCodes().isEmpty());
        final var json = com.kniazkov.cpg.algorithms.GraphSerializer.serialize(graph);
        for (final String bad : List.of("[]", "[1,2]", "[-1]", "[1.5]", "[\"65\"]")) {
            final String malformed = json.replace("\"characterText\"", "\"characterCodes\":" + bad + ",\"characterText\"");
            assertThrows(RuntimeException.class, () -> com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(malformed), bad);
        }
    }
    @Test
    void serializedFallbackMetadataMustBeValidForRestoredProfile() throws Exception {
        final var ascii = CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII);
        final var model = CppTargetDataModel.DEFAULT.withCharacterProfile(ascii.withFallback(
            new CppCharacterFallback(Map.of(0xe9, BigInteger.valueOf(65)), Map.of())));
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("metadata.cpp", "int f() { return '\\u00E9'; }"),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model));
            final var json = com.kniazkov.cpg.algorithms.GraphSerializer.serialize(graph);
            for (final String invalid : List.of("U+00E9=128", "U+0041=65", "U+00E9=-1")) {
                final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                    json.replace("U+00E9=65", invalid));
                final var unit = assertInstanceOf(com.kniazkov.cpg.tree.TranslationUnit.class, restored.root());
                assertThrows(IllegalArgumentException.class, () -> CppTargetModels.forUnit(restored, unit));
            }
        }
    }
}
