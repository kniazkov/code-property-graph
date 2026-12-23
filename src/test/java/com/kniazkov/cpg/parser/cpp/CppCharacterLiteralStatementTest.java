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
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.2/1", title = "Character Literals")
class CppCharacterLiteralStatementTest {
    @Test
    void exactIssueFixturePreservesFourTypedValuesSpellingAndSourceThroughJson() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/character-literals.cpp"));
        assertEquals("int f() { log('A',L'A','ab',L'\\u00E9'); return 0; }\n", text);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                final var original = parser.parse(new StringSource("character-literals.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var statements = assertInstanceOf(TranslationUnit.class, graph.root()).functions()
                        .getFirst().body().statements();
                    final var call = assertInstanceOf(NamedCall.class,
                        assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow());
                    final var spelling = List.of("'A'", "L'A'", "'ab'", "L'\\u00E9'");
                    final var decoded = List.of("A", "A", "ab", "é");
                    final var kinds = List.of(CppIntegralType.CHAR, CppIntegralType.WCHAR_T, CppIntegralType.INT, CppIntegralType.WCHAR_T);
                    final var values = List.of(65, 65, 0x6162, 233);
                    final var types = new java.util.ArrayList<ComputedType>();
                    for (int i = 0; i < spelling.size(); i++) {
                        final var literal = assertInstanceOf(CharacterLiteral.class, call.arguments().get(i));
                        assertEquals(spelling.get(i), literal.spelling());
                        assertEquals(spelling.get(i), CppMacroArgumentCountStatementTest.text(text, literal));
                        assertEquals(decoded.get(i), literal.decoded());
                        assertEquals(i == 1 || i == 3, literal.wide());
                        types.add(check(graph, literal, kinds.get(i), model, BigInteger.valueOf(values.get(i))));
                    }
                    assertSame(types.get(1), types.get(3));
                    assertEquals(3, types.stream().distinct().count());
                    final var tail = assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow();
                    assertSame(types.get(2), CppFunctionMacroExpansionStatementTest.only(graph, tail, Relation.HAS_TYPE));
                    assertEquals(0, graph.property(tail, Properties.CONSTANT_VALUE).orElseThrow());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void signednessAndMulticharacterPackingImplementExplicitTargetPolicy() throws Exception {
        final String text = "int x() { return 'x'; }\nint ab() { return 'ab'; }\nint high() { return '\\xff'; }\n"
            + "int overflow() { return 'abcdef'; }\nint negative() { return '\\xff\\xff\\xff\\xff'; }\n"
            + "int zero() { return '\\0'; }\n";
        final var unsigned = CppTargetDataModel.DEFAULT.withPlainCharSigned(false);
        final var model16 = new CppTargetDataModel(8, 16, 16, 32, 32, true);
        final var model64 = new CppTargetDataModel(8, 16, 64, 64, 64, true);
        final var char16 = new CppTargetDataModel(16, 16, 32, 64, 64, true);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.DEFAULT, unsigned, model16, model64, char16)) {
                final var original = parser.parse(new StringSource("packing.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    check(graph, expression(graph, "x"), CppIntegralType.CHAR, model, BigInteger.valueOf('x'));
                    check(graph, expression(graph, "ab"), CppIntegralType.INT, model,
                        BigInteger.valueOf(model == char16 ? 0x00610062 : 0x6162));
                    final var high = expression(graph, "high");
                    assertEquals("ÿ", high.decoded());
                    check(graph, high, CppIntegralType.CHAR, model,
                        BigInteger.valueOf(model == unsigned || model == char16 ? 255 : -1));
                    final long overflow = model == model16 ? 0x6566 : model == model64 ? 0x616263646566L
                        : model == char16 ? 0x00650066 : 0x63646566;
                    check(graph, expression(graph, "overflow"), CppIntegralType.INT, model, BigInteger.valueOf(overflow));
                    check(graph, expression(graph, "negative"), CppIntegralType.INT, model,
                        BigInteger.valueOf(model == model64 ? 0xffffffffL : model == char16 ? 0x00ff00ff : -1));
                    check(graph, expression(graph, "zero"), CppIntegralType.CHAR, model, BigInteger.ZERO);
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void syntaxOnlyRetainsCharacterValueButDoesNotInventTypeOrSignedConstant() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse("int f() { return '\\0'; }"));
            final var literal = expression(graph, "f");
            assertEquals(BigInteger.ZERO, literal.exactValue());
            assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_TYPE).isEmpty());
            assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
        }
    }

    @Test
    void escapedQuoteMacroAndDirectHaveEqualValuesAndDistinctWrittenOrigin() throws Exception {
        final String text = "#define Q '\\''\nint direct() { return '\\''; }\nint macro() { return Q; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("quote.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var direct = expression(graph, "direct");
                final var macro = expression(graph, "macro");
                final var type = check(graph, direct, CppIntegralType.CHAR, CppTargetDataModel.DEFAULT, BigInteger.valueOf(39));
                assertSame(type, check(graph, macro, CppIntegralType.CHAR, CppTargetDataModel.DEFAULT, BigInteger.valueOf(39)));
                assertEquals("'", macro.decoded());
                assertEquals(direct.spelling(), macro.spelling());
                assertEquals("Q", CppMacroArgumentCountStatementTest.text(text, macro));
                assertTrue(DirectiveLifecycleChecks.targets(graph, direct, Relation.HAS_MACRO_EXPANSION).isEmpty());
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, macro, Relation.HAS_MACRO_EXPANSION);
                final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                assertEquals(direct.spelling(), DirectiveLifecycleChecks.name(graph, token));
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals(direct.spelling(), CppMacroArgumentCountStatementTest.text(text, origin));
            }
        }
    }

    @Test
    void emptyCharacterLiteralDoesNotCreateValueAndRecoversFollowingFunction() throws Exception {
        final String text = "int bad() { return ''; }\nint tail() { return 4; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("empty.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(graph.treeNodes().stream().noneMatch(CharacterLiteral.class::isInstance));
                final var reports = DiagnosticCollector.collect(graph);
                assertFalse(reports.isEmpty());
                assertTrue(reports.stream().anyMatch(r -> r.code().equals("lexicalError")
                    && r.parameters().contains("UNTERMINATED_CHARACTER_LITERAL")
                    && CppMacroArgumentCountStatementTest.text(text, r).contains("'")));
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    @Test
    void invalidEscapeCharactersAreDiagnosedPreciselyAndLeaveFollowingValueAvailable() throws Exception {
        final String text = "int missing() { return '\\x'; }\nint outside() { return '\\x100'; }\n"
            + "int unknown() { return '\\q'; }\nint tail() { return 4; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("invalid-characters.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertEquals(3, DiagnosticCollector.collect(graph).size());
                final var names = List.of("missing", "outside", "unknown");
                final var spelling = List.of("\\x", "\\x100", "\\q");
                final var reason = List.of("missingHexDigits", "numericEscapeOutOfRange", "unspecifiedEscape");
                for (int i = 0; i < names.size(); i++) {
                    final var error = assertInstanceOf(com.kniazkov.cpg.tree.ErrorExpression.class,
                        DirectiveLifecycleChecks.expression(graph, names.get(i)));
                    final var report = assertInstanceOf(com.kniazkov.cpg.tree.Diagnostic.class,
                        CppFunctionMacroExpansionStatementTest.only(graph, error, Relation.HAS_DIAGNOSTIC));
                    assertEquals("syntax.invalidCharacterLiteral", report.code());
                    assertEquals(List.of(spelling.get(i), reason.get(i)), report.parameters());
                    assertEquals(spelling.get(i), CppMacroArgumentCountStatementTest.text(text, report));
                    assertTrue(graph.property(error, Properties.CHARACTER_VALUE).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                }
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    static CharacterLiteral expression(final Graph graph, final String function) {
        return assertInstanceOf(CharacterLiteral.class, DirectiveLifecycleChecks.expression(graph, function));
    }

    static ComputedType check(final Graph graph, final Node occurrence, final CppIntegralType expected,
                              final CppTargetDataModel model, final BigInteger number) {
        final var literal = assertInstanceOf(CharacterLiteral.class, occurrence);
        assertEquals(number, literal.exactValue());
        assertEquals(number, literal.property(Properties.CHARACTER_VALUE).orElseThrow());
        assertTrue(graph.property(literal, Properties.VALUE).isEmpty());
        assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
        assertEquals(expected, CppIntegralType.forNode(graph, literal).orElseThrow());
        assertEquals(expected.layout(model).orElseThrow(), CppIntegralType.layoutForNode(graph, literal).orElseThrow());
        return assertInstanceOf(ComputedType.class, CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_TYPE));
    }
}
