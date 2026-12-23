/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.2/2", title = "Universal Character Names")
class CppUniversalCharacterNameStatementTest {
    @Test
    void bothWidthsAndExactScalarBoundaries() {
        for (final var entry : Map.of(
            "\\u00E9", 0xE9, "\\U0001f600", 0x1F600, "\\u0024", 0x24, "\\u0040", 0x40,
            "\\u0060", 0x60, "\\u00A0", 0xA0, "\\uD7FF", 0xD7FF, "\\uE000", 0xE000,
            "\\U0010FFFF", 0x10FFFF).entrySet()) {
            final String spelling = entry.getKey();
            final var decoded = UniversalCharacterName.decode(spelling + "F", 0, spelling.length() + 1);
            assertEquals(entry.getValue().intValue(), decoded.value());
            assertEquals(spelling.length(), decoded.end());
            assertEquals(Character.toString(decoded.value()) + "F",
                CppStringDecoder.decodeText("\"" + spelling + "F\"", false, '"'));
        }
        for (final var entry : Map.ofEntries(
            Map.entry("\\u0000", "control"), Map.entry("\\u001F", "control"),
            Map.entry("\\u0020", "basicSource"), Map.entry("\\u0041", "basicSource"),
            Map.entry("\\u007e", "basicSource"), Map.entry("\\u007f", "control"), Map.entry("\\u009F", "control"),
            Map.entry("\\uD800", "surrogate"), Map.entry("\\uDFFF", "surrogate"),
            Map.entry("\\U00110000", "outOfRange"), Map.entry("\\UFFFFFFFF", "outOfRange"),
            Map.entry("\\u00", "incomplete"), Map.entry("\\U0000000", "incomplete")).entrySet()) {
            final var error = assertThrows(UniversalCharacterName.Invalid.class,
                () -> UniversalCharacterName.decode(entry.getKey(), 0, entry.getKey().length()));
            assertEquals(entry.getKey(), error.spelling());
            assertEquals(entry.getValue(), error.reason());
            assertEquals(0, error.start());
            assertEquals(entry.getKey().length(), error.end());
        }
        final var incomplete = assertThrows(UniversalCharacterName.Invalid.class,
            () -> UniversalCharacterName.decode("\\u00Ｇ1", 0, 6));
        assertEquals("\\u00", incomplete.spelling());
        assertEquals("incomplete", incomplete.reason());
        assertEquals("\\u0041", CppStringDecoder.decodeText("\"\\\\u0041\"", false, '"'));
    }

    @Test
    void exactIssueFixtureKeepsTheFollowingReturn() throws Exception {
        final String text = Files.readString(CppUcnResearchTest.FIXTURES.resolve("decoder-example.cpp"));
        assertEquals("int f() { \"\\u00E9\"; \"\\u0041\"; return 2; }\n", text);
        final var source = new StringSource("decoder-example.cpp", text);
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
            final var statements = f.body().statements();
            assertEquals("é", assertInstanceOf(StringLiteral.class, assertInstanceOf(ExpressionStatement.class,
                statements.getFirst()).expression().orElseThrow()).value());
            final var report = DiagnosticCollector.collect(graph).getFirst();
            assertEquals("syntax.invalidStringLiteral", report.code());
            assertEquals(List.of("\\u0041", "basicSource"), report.parameters());
            final int start = text.indexOf("\\u0041");
            assertEquals(source.positionAt(start), report.fragment().orElseThrow().begin());
            assertEquals(source.positionAt(start + 6), report.fragment().orElseThrow().end());
            assertEquals(1, DiagnosticCollector.collect(graph).size());
            assertEquals(2, assertInstanceOf(IntegerLiteral.class,
                assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow()).value());
        }
    }

    @Test
    void corpusVectorsAndRecoveryInPublicGraph() throws Exception {
        final var source = new StringSource("ucn.cpp", "int f() { \"\\u00E9\"; \"\\u0041\"; \"\\u001F\"; \"\\u007F\"; return 2; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
                final var statements = f.body().statements();
                assertEquals("é", assertInstanceOf(StringLiteral.class, assertInstanceOf(ExpressionStatement.class,
                    statements.getFirst()).expression().orElseThrow()).value());
                assertEquals(3, DiagnosticCollector.collect(graph).size());
                for (int index = 1; index <= 3; index++) {
                    final String spelling = List.of("\\u0041", "\\u001F", "\\u007F").get(index - 1);
                    final var error = assertInstanceOf(ErrorExpression.class,
                        assertInstanceOf(ExpressionStatement.class, statements.get(index)).expression().orElseThrow());
                    assertEquals("syntax.invalidStringLiteral", error.code());
                    assertEquals(List.of(spelling, index == 1 ? "basicSource" : "control"), error.parameters());
                    final int start = source.text().indexOf(spelling);
                    final var expected = source.fragment(start, start + spelling.length());
                    assertEquals(expected.begin(), error.fragment().orElseThrow().begin());
                    assertEquals(expected.end(), error.fragment().orElseThrow().end());
                }
                assertEquals(2, assertInstanceOf(IntegerLiteral.class,
                    assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow()).value());
            }
        }
    }

    @Test
    void translatedPhysicalUnitsAndAdjacentLiteralRemainBounded() throws Exception {
        final String physicalEscape = "??/u00??/\r\n41";
        final var source = new StringSource("physical.cpp",
            "\t/*😀*/ int f() { \"" + physicalEscape + "\" \"ok\"; return 2; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
                final var error = assertInstanceOf(ErrorExpression.class, assertInstanceOf(ExpressionStatement.class,
                    f.body().statements().getFirst()).expression().orElseThrow());
                assertEquals(List.of("\\u0041", "basicSource"), error.parameters());
                final int start = source.text().indexOf(physicalEscape);
                assertEquals(source.positionAt(start), error.fragment().orElseThrow().begin());
                assertEquals(source.positionAt(start + physicalEscape.length()), error.fragment().orElseThrow().end());
                assertEquals("ok", assertInstanceOf(StringLiteral.class,
                    error.children("recoveredArgument").getFirst()).value());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
                assertEquals(2, assertInstanceOf(IntegerLiteral.class,
                    assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow()).value());
            }
        }
    }
}
