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
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.2/5", title = "Universal Character Names in Character Literals",
    missing = "An explicitly configured implementation-defined fallback encoding for a UCN absent from the primary execution set; current policy rejects it.")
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
}
