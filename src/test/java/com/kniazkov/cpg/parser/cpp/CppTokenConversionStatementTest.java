/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.4/1", title = "Preprocessing Token to Token", missing = {
    "Computed floating literal type and target representability (task #334)"
})
class CppTokenConversionStatementTest {
    @Test
    void exactIssueFixtureConvertsKeywordNameNumbersAndOperatorWithMacroOriginsAfterJson() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lexical/conversion/conversion-example.cpp"));
        assertEquals("#define N 2\nint value() { return N + 1; }\n", text);
        final var source = new StringSource("conversion.cpp", text);
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.reports().isEmpty());
        final var tokens = scan.lexRemaining(source);
        assertTrue(tokens.diagnostics().isEmpty());
        assertEquals(List.of("int", "value", "(", ")", "{", "return", "2", "+", "1", ";", "}", ""),
            tokens.tokens().stream().map(CppToken::spelling).toList());
        assertEquals(List.of(CppToken.Kind.INT, CppToken.Kind.IDENTIFIER, CppToken.Kind.LEFT_PAREN,
            CppToken.Kind.RIGHT_PAREN, CppToken.Kind.LEFT_BRACE, CppToken.Kind.RETURN, CppToken.Kind.DECIMAL_INTEGER,
            CppToken.Kind.PLUS, CppToken.Kind.DECIMAL_INTEGER, CppToken.Kind.SEMICOLON, CppToken.Kind.RIGHT_BRACE,
            CppToken.Kind.EOF), tokens.tokens().stream().map(CppToken::kind).toList());
        assertEquals("N", source.text(tokens.tokens().get(6).fragment()));
        assertEquals("1", source.text(tokens.tokens().get(8).fragment()));
        assertEquals("+", source.text(tokens.tokens().get(7).fragment()));
        assertEquals("int", source.text(tokens.tokens().getFirst().fragment()));
        assertEquals("value", source.text(tokens.tokens().get(1).fragment()));

        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
                assertEquals("value", f.name());
                final var sum = assertInstanceOf(Addition.class, assertInstanceOf(Return.class,
                    f.body().statements().getFirst()).expression().orElseThrow());
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, sum.left()).value());
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, sum.right()).value());
                assertEquals(3, graph.property(sum, Properties.CONSTANT_VALUE).orElseThrow());
                for (final var node : List.of(sum, sum.left(), sum.right())) {
                    assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class,
                        CppFunctionMacroExpansionStatementTest.only(graph, node, Relation.HAS_TYPE)).kind());
                }
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, sum.left(), Relation.HAS_MACRO_EXPANSION);
                assertEquals("N", DirectiveLifecycleChecks.name(graph, expansion));
                final var emitted = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                assertEquals("2", DirectiveLifecycleChecks.name(graph, emitted));
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, emitted, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("2", text.substring(origin.fragment().orElseThrow().begin().offset(), origin.fragment().orElseThrow().end().offset()));
                assertEquals(10, origin.fragment().orElseThrow().begin().offset());
                assertEquals(text.indexOf("N + 1"), sum.left().fragment().orElseThrow().begin().offset());
            }
        }
    }

    @Test
    void directAndGeneratedIntegerFormsConvertToSameExactLiteralsAndOnlyProvedIntTypes() throws Exception {
        final String text = """
            #define OCT 014
            #define HEX 0xC
            #define SUFFIX 0XcLu
            int directOct() { return 014; }
            int macroOct() { return OCT; }
            int directHex() { return 0xC; }
            int macroHex() { return HEX; }
            int directSuffix() { return 0XcLu; }
            int macroSuffix() { return SUFFIX; }
            """;
        final var source = new StringSource("integer-conversion.cpp", text);
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.reports().isEmpty());
        final var ordinary = scan.lexRemaining(source);
        final var candidates = ordinary.tokens().stream().filter(t -> t.kind() == CppToken.Kind.DECIMAL_INTEGER).toList();
        assertEquals(List.of("014", "014", "0xC", "0xC", "0XcLu", "0XcLu"),
            candidates.stream().map(CppToken::spelling).toList());
        assertEquals(List.of("014", "OCT", "0xC", "HEX", "0XcLu", "SUFFIX"),
            candidates.stream().map(t -> source.text(t.fragment())).toList());
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var functions = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
                for (int i = 0; i < candidates.size(); i++) {
                    final var literal = assertInstanceOf(IntegerLiteral.class,
                        assertInstanceOf(Return.class, functions.get(i).body().statements().getFirst()).expression().orElseThrow());
                    assertEquals(candidates.get(i).spelling(), literal.spelling());
                    assertEquals(java.math.BigInteger.valueOf(12), literal.exactValue());
                    assertEquals(candidates.get(i).fragment().begin(), literal.fragment().orElseThrow().begin());
                    assertEquals(candidates.get(i).fragment().end(), literal.fragment().orElseThrow().end());
                    if (i < 4) {
                        CppIntegerLiteralFormsStatementTest.assertInt(graph, literal);
                        assertEquals(12, graph.property(literal, Properties.CONSTANT_VALUE).orElseThrow());
                    } else {
                        CppIntegerLiteralFormsStatementTest.assertSelectedWithoutConstant(graph, literal, ComputedType.Kind.UNSIGNED_LONG);
                    }
                    if (i % 2 == 1) {
                        final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_MACRO_EXPANSION);
                        final var emitted = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                        assertEquals(literal.spelling(), DirectiveLifecycleChecks.name(graph, emitted));
                        final var origin = CppFunctionMacroExpansionStatementTest.only(graph, emitted, Relation.MACRO_TOKEN_ORIGIN);
                        final var range = origin.fragment().orElseThrow();
                        assertEquals(literal.spelling(), text.substring(range.begin().offset(), range.end().offset()));
                    }
                }
            }
        }
    }

    @Test
    void otherTokenProducesOnePreciseLexicalErrorOnlyWhenItReachesOrdinarySyntax() throws Exception {
        final String text = """
            #define BAD @
            #define STR(x) #x
            const char* quoted() { return "@"; }
            const char* stringized() { return STR(@); }
            #if 0
            int inactive() { return @; }
            #endif
            int active() { return @; }
            int generated() { return BAD; }
            int tail() { return 3; }
            """;
        final var source = new StringSource("other.cpp", text);
        final var raw = PreprocessingLexer.lex(source);
        assertEquals(4, raw.stream().filter(t -> t.spelling().equals("@") && t.kind() == PreprocessingLexer.Kind.OTHER).count());
        final var scan = CppPreprocessor.scan(source);
        final var remaining = scan.lexRemaining(source);
        assertEquals(2, remaining.tokens().stream().filter(t -> t.kind() == CppToken.Kind.INVALID && t.spelling().equals("@")).count());
        assertEquals(2, remaining.diagnostics().size());
        assertEquals(List.of(CppLexer.ErrorKind.UNKNOWN_SYMBOL, CppLexer.ErrorKind.UNKNOWN_SYMBOL),
            remaining.diagnostics().stream().map(CppLexer.Diagnostic::kind).toList());
        assertEquals(List.of("@", "BAD"), remaining.diagnostics().stream().map(d -> source.text(d.fragment())).toList());
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var findings = DiagnosticCollector.collect(graph);
                assertEquals(2, findings.size());
                for (int i = 0; i < 2; i++) {
                    final var finding = findings.get(i);
                    assertEquals("lexicalError", finding.code());
                    assertEquals(List.of("UNKNOWN_SYMBOL"), finding.parameters());
                    assertEquals(Diagnostic.Phase.LEXICAL, finding.phase());
                    assertEquals(Diagnostic.Severity.ERROR, finding.severity());
                    final var range = finding.fragment().orElseThrow();
                    assertEquals(i == 0 ? "@" : "BAD", text.substring(range.begin().offset(), range.end().offset()));
                    assertEquals(i + 8, range.begin().line());
                }
                assertEquals(List.of("quoted", "stringized", "active", "generated", "tail"),
                    assertInstanceOf(TranslationUnit.class, graph.root()).functions().stream().map(Function::name).toList());
                assertEquals(List.of("@", "@"), graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).map(StringLiteral::value).toList());
                assertEquals(3, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    @Test
    void historicalLexicalErrorStoredAsSyntaxDoesNotAcquireDuplicateDiagnosticAfterJson() throws Exception {
        final var source = new StringSource("legacy.cpp", "@;");
        final var range = source.fragment(0, 2);
        final var error = new com.kniazkov.cpg.tree.ErrorStatement(range, "lexicalError", List.of("UNKNOWN_SYMBOL"));
        final var legacy = new Diagnostic(range, Diagnostic.Phase.SYNTAX, Diagnostic.Severity.ERROR,
            error.code(), error.parameters());
        final var graph = com.kniazkov.cpg.graph.Graph.builder().setRoot(error)
            .addEdge(error, legacy, Relation.HAS_DIAGNOSTIC).create();
        final var findings = DiagnosticCollector.collect(DirectiveLifecycleChecks.roundTrip(graph));
        assertEquals(1, findings.size());
        assertEquals(Diagnostic.Phase.SYNTAX, findings.getFirst().phase());
        assertEquals("lexicalError", findings.getFirst().code());
        assertEquals(2, findings.getFirst().fragment().orElseThrow().end().offset());
    }

    @Test
    void floatingTokensConvertToOrdinarySyntaxThroughDirectAndMacroPaths() throws Exception {
        final String text = "#define FLOAT 1.5F\nint direct() { return 1.5F; }\nint generated() { return FLOAT; }\n";
        final var source = new StringSource("float-conversion.cpp", text);
        final var tokens = CppPreprocessor.scan(source).lexRemaining(source).tokens().stream()
            .filter(token -> token.kind() == CppToken.Kind.FLOATING_LITERAL).toList();
        assertEquals(List.of("1.5F", "1.5F"), tokens.stream().map(CppToken::spelling).toList());
        assertEquals(List.of("1.5F", "FLOAT"), tokens.stream().map(t -> source.text(t.fragment())).toList());
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var vector = new CppFloatingLiteralStatementTest.Vector("1.5F", "1.5", 0,
                    com.kniazkov.cpg.tree.FloatingLiteral.Precision.FLOAT, 15, -1);
                CppFloatingLiteralStatementTest.check(graph, CppFloatingLiteralStatementTest.expression(graph, "direct"), vector);
                final var generated = CppFloatingLiteralStatementTest.expression(graph, "generated");
                CppFloatingLiteralStatementTest.check(graph, generated, vector);
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, generated, Relation.HAS_MACRO_EXPANSION);
                assertEquals("FLOAT", DirectiveLifecycleChecks.name(graph, expansion));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void letterAndWideCharacterBecomeTypedLanguageValues() throws Exception {
        final String text = "#define C L'a'\nint direct() { return 'a'; }\nint generated() { return C; }\nint tail() { return 3; }\n";
        final var source = new StringSource("characters.cpp", text);
        final var remaining = CppPreprocessor.scan(source).lexRemaining(source);
        assertTrue(remaining.diagnostics().isEmpty());
        final var characters = remaining.tokens().stream().filter(t -> t.kind() == CppToken.Kind.CHARACTER_LITERAL
            || t.kind() == CppToken.Kind.WIDE_CHARACTER_LITERAL).toList();
        assertEquals(List.of("'a'", "L'a'"), characters.stream().map(CppToken::spelling).toList());
        assertEquals(List.of("'a'", "C"), characters.stream().map(t -> source.text(t.fragment())).toList());
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var direct = CppCharacterLiteralStatementTest.expression(graph, "direct");
                final var generated = CppCharacterLiteralStatementTest.expression(graph, "generated");
                CppCharacterLiteralStatementTest.check(graph, direct, com.kniazkov.cpg.analysis.CppIntegralType.CHAR,
                    CppTargetDataModel.DEFAULT, java.math.BigInteger.valueOf(97));
                CppCharacterLiteralStatementTest.check(graph, generated, com.kniazkov.cpg.analysis.CppIntegralType.WCHAR_T,
                    CppTargetDataModel.DEFAULT, java.math.BigInteger.valueOf(97));
                assertEquals("'a'", direct.spelling());
                assertEquals("L'a'", generated.spelling());
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, generated, Relation.HAS_MACRO_EXPANSION);
                assertEquals("C", DirectiveLifecycleChecks.name(graph, expansion));
                assertEquals(3, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }
}
