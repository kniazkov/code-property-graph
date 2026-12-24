/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.2/3", title = "Escape Sequences")
class CppEscapeSequencesStatementTest {
    static final CppCharacterProfile PROFILE = CppTargetDataModel.DEFAULT.characterProfile();

    @Test
    void ordinaryCharacterEscapeVectorsAreTypedInThePublicParser() throws Exception {
        final var escapes = List.of("a", "b", "f", "n", "r", "t", "v", "'", "\"", "?", "\\");
        final var codes = List.of(7, 8, 12, 10, 13, 9, 11, 39, 34, 63, 92);
        final var text = new StringBuilder();
        for (int i = 0; i < escapes.size(); i++) {
            text.append("int f").append(i).append("() { return '\\").append(escapes.get(i)).append("'; }\n");
        }
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text.toString());
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                for (int i = 0; i < escapes.size(); i++) {
                    final var literal = CppCharacterLiteralStatementTest.expression(graph, "f" + i);
                    assertEquals(1, literal.characterCount());
                    CppCharacterLiteralStatementTest.check(graph, literal,
                        com.kniazkov.cpg.analysis.CppIntegralType.CHAR, CppTargetDataModel.DEFAULT,
                        java.math.BigInteger.valueOf(codes.get(i)));
                }
            }
        }
    }

    @Test
    void exactIssueFixtureRetainsAllValuesSpellingsAndRangesThroughJson() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/escape-sequences.cpp"));
        assertEquals("int f() { log(\"\\101\", \"\\x41\", \"\\n\"); return 0; }\n", text);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("escape-sequences.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var statements = assertInstanceOf(TranslationUnit.class, graph.root())
                    .functions().getFirst().body().statements();
                final var call = assertInstanceOf(NamedCall.class,
                    assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow());
                assertEquals(3, call.arguments().size());
                final var expected = List.of("\\101", "\\x41", "\\n");
                final var values = List.of("A", "A", "\n");
                for (int i = 0; i < expected.size(); i++) {
                    final var string = assertInstanceOf(StringLiteral.class, call.arguments().get(i));
                    assertEquals(values.get(i), string.value());
                    final String spelling = "\"" + expected.get(i) + "\"";
                    assertEquals(spelling, string.spelling().orElseThrow());
                    assertEquals(spelling, CppMacroArgumentCountStatementTest.text(text, string));
                    assertFalse(string.wide());
                    assertTrue(string.parts().isEmpty());
                    CppStringArrayTest.array(graph, string, com.kniazkov.cpg.tree.ComputedType.Kind.CHAR, 2);
                    assertEquals(List.of(java.math.BigInteger.valueOf(values.get(i).codePointAt(0)), java.math.BigInteger.ZERO),
                        string.executionCodes().orElseThrow());
                    assertTrue(graph.property(string, Properties.CONSTANT_VALUE).isEmpty());
                }
                final var tail = assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow();
                assertEquals(0, graph.property(tail, Properties.CONSTANT_VALUE).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void allSimpleEscapeNamesDenoteOneExecutionCharacterWithEitherDelimiter() {
        final var escapes = List.of("a", "b", "f", "n", "r", "t", "v", "'", "\"", "?", "\\");
        final var codes = List.of(7, 8, 12, 10, 13, 9, 11, 39, 34, 63, 92);
        for (int i = 0; i < escapes.size(); i++) {
            final String escaped = "\\" + escapes.get(i);
            for (final char quote : new char[]{'\'', '"'}) {
                for (final boolean wide : List.of(false, true)) {
                    final String literal = (wide ? "L" : "") + quote + escaped + quote;
                    final String decoded = CppStringDecoder.decodeText(literal, wide, quote, PROFILE);
                    assertEquals(1, decoded.codePointCount(0, decoded.length()));
                    assertEquals(List.of(codes.get(i)), PROFILE.codes(decoded, wide));
                }
            }
        }
        // A question mark and a double quote may be written literally in a character token.
        assertEquals("?", CppStringDecoder.decodeText("'?'", false, '\'', PROFILE));
        assertEquals("\"", CppStringDecoder.decodeText("'\"'", false, '\'', PROFILE));
    }

    @Test
    void directAndMacroSimpleEscapePreserveValuesAndTokenOrigin() throws Exception {
        final String text = "#define ESC \"\\n\\'\\\\\\?\"\n"
            + "int direct() { return \"\\n\\'\\\\\\?\"; }\nint expanded() { return ESC; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("macro-escape.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var direct = assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "direct"));
                final var expanded = assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "expanded"));
                assertEquals(List.of(10, 39, 92, 63), direct.value().codePoints().boxed().toList());
                assertEquals(direct.value(), expanded.value());
                assertEquals(direct.spelling(), expanded.spelling());
                assertEquals("ESC", CppMacroArgumentCountStatementTest.text(text, expanded));
                assertTrue(DirectiveLifecycleChecks.targets(graph, direct, Relation.HAS_MACRO_EXPANSION).isEmpty());
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, expanded, Relation.HAS_MACRO_EXPANSION);
                final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                assertEquals(expanded.spelling().orElseThrow(), DirectiveLifecycleChecks.name(graph, token));
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals(expanded.spelling().orElseThrow(), CppMacroArgumentCountStatementTest.text(text, origin));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void unspecifiedEscapeIsDiagnosedConservativelyWithoutAValueOrFollowingTokenLoss() throws Exception {
        final var character = assertThrows(CppStringDecoder.InvalidEscape.class,
            () -> CppStringDecoder.decodeText("'\\q'", false, '\'', PROFILE));
        assertEquals("unspecifiedEscape", character.reason());
        assertEquals("\\q", character.spelling());
        final String text = "#define BAD \"\\q\"\nint bad() { return \"x\\qz\"; }\n"
            + "int macro() { return BAD; }\nint tail() { return 4; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("bad-escape.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertEquals(2, DiagnosticCollector.collect(graph).size());
                assertError(graph, text, "bad", "\\q", "\\q", "unspecifiedEscape");
                assertError(graph, text, "macro", "BAD", "\\q", "unspecifiedEscape");
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    static void assertError(final Graph graph, final String source, final String function,
                            final String physical, final String escape, final String reason) {
        final var error = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, function));
        assertEquals("syntax.invalidStringLiteral", error.code());
        assertTrue(graph.property(error, StringLiteral.STRING_VALUE).isEmpty());
        assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
        final var report = assertInstanceOf(com.kniazkov.cpg.tree.Diagnostic.class,
            CppFunctionMacroExpansionStatementTest.only(graph, error, Relation.HAS_DIAGNOSTIC));
        assertEquals("syntax.invalidStringLiteral", report.code());
        assertEquals(List.of(escape, reason), report.parameters());
        assertEquals(physical, CppMacroArgumentCountStatementTest.text(source, report));
        assertEquals(error.fragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
        assertEquals(error.fragment().orElseThrow().end(), report.fragment().orElseThrow().end());
    }
}
