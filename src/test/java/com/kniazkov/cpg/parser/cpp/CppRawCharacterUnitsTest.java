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
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.CharacterCodes;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppRawCharacterUnitsTest {
    @Test
    void rawCharacterAndStringUnitsAgreeAcrossExplicitProfiles() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/raw-character-units.cpp"));
        assertEquals("int f() { log('\\xFF', L'\\xD800', L'\\x110000'); return 1; }\n", source);
        final var ascii = CppTargetDataModel.DEFAULT.withCharacterProfile(
            CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII));
        final var models = List.of(CppTargetDataModel.DEFAULT, ascii, ascii.withPlainCharSigned(false),
            ascii.withNarrowStringEncoding(CppNarrowStringEncoding.UTF8));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : models) {
                final var options = TranslationUnitOptions.DEFAULT.withCppDataModel(model);
                final String both = source + "int strings(){log(\"\\xFF\",L\"\\xD800\",L\"\\x110000\");return 1;}";
                final var original = parser.parse(new StringSource("raw-units.cpp", both), options);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var functions = ((TranslationUnit) graph.root()).functions();
                    final var chars = assertInstanceOf(NamedCall.class, ((ExpressionStatement) functions.getFirst().body().statements()
                        .getFirst()).expression().orElseThrow()).arguments();
                    final var strings = assertInstanceOf(NamedCall.class, ((ExpressionStatement) functions.getLast().body().statements()
                        .getFirst()).expression().orElseThrow()).arguments();
                    final int[] units = {255, 0xd800, 0x110000};
                    for (int i = 0; i < units.length; i++) {
                        final var literal = assertInstanceOf(CharacterLiteral.class, chars.get(i));
                        final var string = assertInstanceOf(StringLiteral.class, strings.get(i));
                        assertEquals(List.of(BigInteger.valueOf(units[i])), literal.executionCodes().orElseThrow());
                        assertEquals(List.of(BigInteger.valueOf(units[i]), BigInteger.ZERO), string.executionCodes().orElseThrow());
                        assertEquals(1, literal.characterCount());
                        assertEquals(literal.spelling(), CppMacroArgumentCountStatementTest.text(both, literal));
                        if (i == 0) {
                            assertEquals("ÿ", literal.decoded());
                            assertEquals("ÿ", string.value());
                        } else {
                            assertTrue(literal.decodedValue().isEmpty());
                            assertTrue(string.decodedValue().isEmpty());
                            assertTrue(literal.property(Properties.CHARACTER_TEXT_UNAVAILABLE).orElseThrow());
                            assertThrows(IllegalStateException.class, literal::decoded);
                        }
                        CppCharacterLiteralStatementTest.check(graph, literal,
                            i == 0 ? CppIntegralType.CHAR : CppIntegralType.WCHAR_T, model,
                            BigInteger.valueOf(i == 0 && model.plainCharSigned() ? -1 : units[i]));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void rawUnitsKeepMulticharacterAndTargetDomainPolicy() throws Exception {
        final var ascii = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII));
        try (var parser = new Parser(Language.CPP03)) {
            final String source = "int n(){return 'A\\xFF';} int w(){return L'A\\xD800';} "
                + "int bad(){return '\\x100';} int badwide(){return L'\\x80000000';} "
                + "int invalid(){return L'\\uD800';} int tail(){return 4;}";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("multi.cpp", source),
                TranslationUnitOptions.DEFAULT.withCppDataModel(ascii)));
            final var narrow = CppCharacterLiteralStatementTest.expression(graph, "n");
            assertEquals("Aÿ", narrow.decoded());
            assertEquals(2, narrow.characterCount());
            assertEquals(List.of(BigInteger.valueOf(65), BigInteger.valueOf(255)), narrow.executionCodes().orElseThrow());
            CppCharacterLiteralStatementTest.check(graph, narrow, CppIntegralType.INT, ascii, BigInteger.valueOf(0x41ff));
            final var wide = CppCharacterLiteralStatementTest.expression(graph, "w");
            assertTrue(wide.decodedValue().isEmpty());
            assertEquals(2, wide.characterCount());
            assertEquals(List.of(BigInteger.valueOf(65), BigInteger.valueOf(0xd800)), wide.executionCodes().orElseThrow());
            CppCharacterLiteralStatementTest.check(graph, wide, CppIntegralType.WCHAR_T, ascii, BigInteger.valueOf(0xd800));
            assertEquals(3, DiagnosticCollector.collect(graph).size());
            for (final String name : List.of("bad", "badwide", "invalid")) {
                final var error = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, name));
                assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                assertEquals(name.equals("invalid") ? "surrogate" : "numericEscapeOutOfRange", error.parameters().getLast());
            }
            assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());

            final var unsigned = CppTargetDataModel.DEFAULT.withCharacterProfile(new CppCharacterProfile(
                CppExecutionEncoding.LATIN1, CppExecutionEncoding.UNICODE_SCALAR, CppIntegralType.UNSIGNED_INT));
            final var high = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("unsigned.cpp",
                "int f(){ return L'\\xFFFFFFFF'; }"), TranslationUnitOptions.DEFAULT.withCppDataModel(unsigned)));
            final var literal = CppCharacterLiteralStatementTest.expression(high, "f");
            assertTrue(literal.decodedValue().isEmpty());
            assertEquals(List.of(BigInteger.valueOf(0xffffffffL)), literal.executionCodes().orElseThrow());
            CppCharacterLiteralStatementTest.check(high, literal, CppIntegralType.WCHAR_T, unsigned, BigInteger.valueOf(0xffffffffL));
            assertTrue(DiagnosticCollector.collect(high).isEmpty());

            final var bmp = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16);
            final var limited = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("bmp.cpp",
                "int f(){return L'\\xD800';} int bad(){return L'\\x110000';}"), TranslationUnitOptions.DEFAULT.withCppDataModel(bmp)));
            CppCharacterLiteralStatementTest.check(limited, CppCharacterLiteralStatementTest.expression(limited, "f"),
                CppIntegralType.WCHAR_T, bmp, BigInteger.valueOf(0xd800));
            assertEquals(1, DiagnosticCollector.collect(limited).size());
        }
    }

    @Test
    void numericStorageBypassesFallbackButDirectUcnAndPreprocessingRemainIndependent() throws Exception {
        final var ascii = CppCharacterProfile.LATIN1_WCHAR32.withNarrow(CppExecutionEncoding.ASCII);
        final var mapped = ascii.withFallback(new CppCharacterFallback(Map.of(0xe9, BigInteger.valueOf(65)), Map.of()));
        final String source = "#define RAW '\\xE9'\n#if '\\xE9' == 233\n"
            + "int raw(){return RAW;} int ucn(){return '\\u00E9';} int direct(){return 'é';} "
            + "int str(){return \"\\xE9\";} int mapped(){return \"\\u00E9\";}\n#endif";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("mapping.cpp", source),
                TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.DEFAULT.withCharacterProfile(mapped))));
            final var raw = CppCharacterLiteralStatementTest.expression(graph, "raw");
            assertEquals(List.of(BigInteger.valueOf(233)), raw.executionCodes().orElseThrow());
            assertEquals(BigInteger.valueOf(-23), raw.exactValue());
            assertEquals("RAW", CppMacroArgumentCountStatementTest.text(source, raw));
            final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, raw, Relation.HAS_MACRO_EXPANSION);
            final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
            assertEquals("'\\xE9'", DirectiveLifecycleChecks.name(graph, token));
            for (final String name : List.of("ucn", "direct")) {
                final var literal = CppCharacterLiteralStatementTest.expression(graph, name);
                assertEquals("é", literal.decoded());
                assertEquals(List.of(BigInteger.valueOf(65)), literal.executionCodes().orElseThrow());
                assertEquals(BigInteger.valueOf(65), literal.exactValue());
            }
            assertEquals(List.of(BigInteger.valueOf(233), BigInteger.ZERO), assertInstanceOf(StringLiteral.class,
                DirectiveLifecycleChecks.expression(graph, "str")).executionCodes().orElseThrow());
            assertEquals(List.of(BigInteger.valueOf(65), BigInteger.ZERO), assertInstanceOf(StringLiteral.class,
                DirectiveLifecycleChecks.expression(graph, "mapped")).executionCodes().orElseThrow());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void simpleEscapesAndQuotesHaveTheSameActualTokenMeaning() throws Exception {
        final List<String> escapes = List.of("\\a", "\\b", "\\f", "\\n", "\\r", "\\t", "\\v", "\\'", "\\" + '"', "\\?", "\\\\");
        final List<Integer> expected = List.of(7, 8, 12, 10, 13, 9, 11, 39, 34, 63, 92);
        // An unescaped double quote closes a token, rather than becoming a string element.
        final var boundary = CppLexer.lex(new StringSource("quote.cpp", "\"a\"b\"c\""));
        assertEquals(List.of(CppToken.Kind.STRING_LITERAL, CppToken.Kind.IDENTIFIER, CppToken.Kind.STRING_LITERAL,
            CppToken.Kind.EOF), boundary.tokens().stream().map(CppToken::kind).toList());
        assertEquals(List.of("\"a\"", "b", "\"c\"", ""), boundary.tokens().stream().map(CppToken::spelling).toList());
        try (var parser = new Parser(Language.CPP03)) {
            for (final String prefix : List.of("", "L")) {
                final var source = new StringBuilder("int f(){ log(");
                for (final String escape : escapes) {
                    source.append(prefix).append("'").append(escape).append("',")
                        .append(prefix).append("\"").append(escape).append("\",");
                }
                source.append(prefix).append("\"'\",").append(prefix).append("'\"');return 1;}");
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source.toString()));
                final var uses = assertInstanceOf(NamedCall.class, ((ExpressionStatement) ((TranslationUnit) graph.root())
                    .functions().getFirst().body().statements().getFirst()).expression().orElseThrow()).arguments();
                assertEquals(2 * escapes.size() + 2, uses.size());
                for (int i = 0; i < escapes.size(); i++) {
                    final var character = assertInstanceOf(CharacterLiteral.class, uses.get(2 * i));
                    final var string = assertInstanceOf(StringLiteral.class, uses.get(2 * i + 1));
                    final var code = BigInteger.valueOf(expected.get(i));
                    assertEquals(List.of(code), character.executionCodes().orElseThrow());
                    assertEquals(List.of(code, BigInteger.ZERO), string.executionCodes().orElseThrow());
                    assertEquals(character.decoded(), string.value());
                }
                assertEquals("'", assertInstanceOf(StringLiteral.class, uses.get(2 * escapes.size())).value());
                assertEquals("\"", assertInstanceOf(CharacterLiteral.class, uses.getLast()).decoded());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void optionalProjectionAndHistoricalBuilderAreConsistent() throws Exception {
        final var old = new CharacterLiteral(null, "A", false, "'A'", BigInteger.valueOf(65));
        assertEquals("A", old.decoded());
        assertEquals(1, old.characterCount());
        assertTrue(old.executionCodes().isEmpty());
        final var malformed = CharacterLiteral.TYPE.builder();
        assertTrue(malformed.setProperty(Properties.WIDE, true));
        assertTrue(malformed.setProperty(Properties.RAW_SPELLING, "L'\\xD800'"));
        assertTrue(malformed.setProperty(Properties.CHARACTER_VALUE, BigInteger.valueOf(0xd800)));
        assertFalse(malformed.valid());
        assertTrue(malformed.setProperty(Properties.CHARACTER_TEXT_UNAVAILABLE, true));
        assertTrue(malformed.setProperty(Properties.CHARACTER_CODES, new CharacterCodes(List.of(BigInteger.valueOf(65)))));
        assertFalse(malformed.valid());
        assertTrue(malformed.setProperty(Properties.CHARACTER_CODES, new CharacterCodes(List.of(BigInteger.valueOf(0xd800)))));
        assertTrue(malformed.valid());
        final var raw = assertInstanceOf(CharacterLiteral.class, malformed.create());
        assertTrue(raw.decodedValue().isEmpty());
        assertEquals(1, raw.characterCount());
        assertTrue(malformed.setProperty(Properties.CHARACTER_TEXT, "A"));
        assertFalse(malformed.valid());

        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f(){return L'\\xD800';}");
            final String json = GraphSerializer.serialize(graph);
            assertTrue(json.contains("characterTextUnavailable"));
            assertThrows(IllegalArgumentException.class, () -> GraphDeserializer.deserializeOrThrow(
                json.replace("characterTextUnavailable", "characterTextUnavailableBogus")));
            final var restored = GraphDeserializer.deserializeOrThrow(json);
            final var literal = CppCharacterLiteralStatementTest.expression(restored, "f");
            assertEquals(CppCharacterLiteralStatementTest.expression(graph, "f").properties(), literal.properties());
            final var replacement = CharacterLiteral.raw(literal.fragment().orElseThrow(), literal.wide(), literal.spelling(),
                literal.exactValue(), literal.executionCodes().orElseThrow());
            final var unit = assertInstanceOf(TranslationUnit.class, com.kniazkov.cpg.algorithms.NodeReplacer.replace(
                restored.root(), Map.of(literal, replacement)).orElseThrow());
            assertSame(replacement, ((com.kniazkov.cpg.tree.Return) unit.functions().getFirst().body().statements().getFirst())
                .expression().orElseThrow());
        }
    }
}
