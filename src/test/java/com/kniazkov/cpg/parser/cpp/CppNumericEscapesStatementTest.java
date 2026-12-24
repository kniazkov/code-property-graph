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
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.2/4", title = "Octal and Hexadecimal Escapes")
class CppNumericEscapesStatementTest {
    private static final CppCharacterProfile PROFILE = CppTargetDataModel.DEFAULT.characterProfile();

    @Test
    void ordinaryNumericCharacterVectorsAreTypedAcrossSignedAndUnsignedProfiles() throws Exception {
        final String text = "int oct() { return '\\101'; } int hex() { return '\\x41'; } "
            + "int zero() { return '\\0'; } int high() { return '\\xFF'; } int wide() { return L'\\xFF'; }";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.DEFAULT, CppTargetDataModel.DEFAULT.withPlainCharSigned(false))) {
                final var original = parser.parse(new StringSource("numeric-character.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var names = List.of("oct", "hex", "zero", "high", "wide");
                    final var values = List.of(65, 65, 0, model.plainCharSigned() ? -1 : 255, 255);
                    for (int i = 0; i < names.size(); i++) {
                        final var literal = CppCharacterLiteralStatementTest.expression(graph, names.get(i));
                        CppCharacterLiteralStatementTest.check(graph, literal,
                            i == 4 ? com.kniazkov.cpg.analysis.CppIntegralType.WCHAR_T : com.kniazkov.cpg.analysis.CppIntegralType.CHAR,
                            model, java.math.BigInteger.valueOf(values.get(i)));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void numericCharacterVectorsUseOneToThreeOctalDigitsAndUnboundedHexRuns() {
        for (final var vector : List.of(new Vector("\\101", "A"), new Vector("\\x41", "A"),
            new Vector("\\0", "\0"), new Vector("\\1", "\u0001"), new Vector("\\12", "\n"),
            new Vector("\\1011", "A1"), new Vector("\\128", "\n8"), new Vector("\\x41G", "AG"),
            new Vector("\\x" + "0".repeat(4096) + "41", "A"))) {
            for (final char quote : new char[]{'\'', '"'}) {
                assertEquals(vector.decoded(), CppStringDecoder.decodeText(quote + vector.escape() + quote, false, quote, PROFILE));
            }
        }
    }

    @Test
    void numericDigitsStopAtTokenBoundaryBeforeConcatenationAndRemainInOneTokenOtherwise() throws Exception {
        final String text = "int separate() { return \"\\xA\" \"B\"; }\n"
            + "int combined() { return \"\\xAB\"; }\nint octal() { return \"\\1011\"; }\n"
            + "int zero() { return \"\\0\"; }\nint empty() { return \"\"; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("digits.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var separate = assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "separate"));
                final var combined = assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "combined"));
                assertEquals(List.of(10, 66), separate.value().codePoints().boxed().toList());
                assertEquals(List.of("\"\\xA\"", "\"B\""), separate.parts().stream().map(p -> p.spelling()).toList());
                assertTrue(separate.spelling().isEmpty());
                assertEquals(List.of(171), combined.value().codePoints().boxed().toList());
                assertEquals("\"\\xAB\"", combined.spelling().orElseThrow());
                assertEquals("A1", assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "octal")).value());
                assertEquals("\0", assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "zero")).value());
                assertEquals("", assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "empty")).value());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void consumesTheWholeOverflowingRunAndReportsMissingDigitsWithoutTruncating() throws Exception {
        final String huge = "\\x" + "f".repeat(4096);
        final var missing = assertThrows(CppStringDecoder.InvalidEscape.class,
            () -> CppStringDecoder.decodeText("'\\x'", false, '\'', PROFILE));
        assertEquals("missingHexDigits", missing.reason());
        final var outside = assertThrows(CppStringDecoder.InvalidEscape.class,
            () -> CppStringDecoder.decodeText("'" + huge + "'", false, '\'', PROFILE));
        assertEquals(huge, outside.spelling());
        assertEquals("numericEscapeOutOfRange", outside.reason());
        final String text = "int missing() { return \"z\\xG\"; }\nint huge() { return \"" + huge + "G\"; }\n"
            + "int octal() { return \"\\7777\"; }\nint splice() { return \"\\x1\\\n00\"; }\n"
            + "int tail() { return 4; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("out-of-range.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertEquals(4, DiagnosticCollector.collect(graph).size());
                CppEscapeSequencesStatementTest.assertError(graph, text, "missing", "\\x", "\\x", "missingHexDigits");
                CppEscapeSequencesStatementTest.assertError(graph, text, "huge", huge, huge, "numericEscapeOutOfRange");
                CppEscapeSequencesStatementTest.assertError(graph, text, "octal", "\\777", "\\777", "numericEscapeOutOfRange");
                CppEscapeSequencesStatementTest.assertError(graph, text, "splice", "\\x1\\\n00", "\\x100", "numericEscapeOutOfRange");
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    @Test
    void ordinaryStringNumericUnitsUseTargetStorageButPreprocessorDoesNot() throws Exception {
        final var ascii = CppTargetDataModel.DEFAULT.withCharacterProfile(PROFILE.withNarrow(CppExecutionEncoding.ASCII));
        final var bmp = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16);
        final String text = "#if '\\xff' == 255 && L'\\x1f600' == 0x1f600\n"
            + "int narrow() { return \"\\xFF\"; }\nint wide() { return L\"\\x1f600\"; }\n"
            + "int surrogate() { return L\"\\xd800\"; }\nint tail() { return 4; }\n#endif\n";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.DEFAULT, ascii, bmp)) {
                final var original = parser.parse(new StringSource("profile.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var narrow = DirectiveLifecycleChecks.expression(graph, "narrow");
                    final var wide = DirectiveLifecycleChecks.expression(graph, "wide");
                    assertEquals(model == bmp ? 1 : 0, DiagnosticCollector.collect(graph).size());
                    // Numeric string escapes represent storage units even under ASCII.
                    final var literal = assertInstanceOf(StringLiteral.class, narrow);
                    assertEquals(List.of(255), literal.value().codePoints().boxed().toList());
                    assertEquals(List.of(java.math.BigInteger.valueOf(255), java.math.BigInteger.ZERO),
                        literal.executionCodes().orElseThrow());
                    if (model == bmp) {
                        CppEscapeSequencesStatementTest.assertError(graph, text, "wide", "\\x1f600", "\\x1f600", "numericEscapeOutOfRange");
                    } else {
                        assertEquals(List.of(0x1f600), assertInstanceOf(StringLiteral.class, wide).value().codePoints().boxed().toList());
                    }
                    final var surrogate = assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "surrogate"));
                    assertTrue(surrogate.decodedValue().isEmpty());
                    assertEquals(List.of(java.math.BigInteger.valueOf(0xd800), java.math.BigInteger.ZERO),
                        surrogate.executionCodes().orElseThrow());
                    assertEquals("L\"\\xd800\"", surrogate.spelling().orElseThrow());
                    assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
                }
            }
        }
    }

    @Test
    void invalidAdjacentTokenHasNoAggregateAndPreservesValidRecoveryParts() throws Exception {
        final String text = "int f() { return \"A\" \"\\x\" \"B\"; }\nint tail() { return 4; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("parts.cpp", text)));
            final var error = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, "f"));
            CppEscapeSequencesStatementTest.assertError(graph, text, "f", "\\x", "\\x", "missingHexDigits");
            assertEquals(List.of("A", "B"), error.children("recoveredArgument").stream()
                .map(p -> assertInstanceOf(StringLiteral.class, p).value()).toList());
            assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
        }
    }

    private record Vector(String escape, String decoded) {}
}
