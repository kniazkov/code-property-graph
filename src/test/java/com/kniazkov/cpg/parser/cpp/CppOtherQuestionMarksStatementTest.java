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
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.3/3", title = "Other Question Marks")
class CppOtherQuestionMarksStatementTest {

    @Test
    void everyOtherBasicThirdCharacterRetainsQuestionMarksAndOverlapsAreLeftToRight() {
        for (int unit = 0; unit <= 127; unit++) {
            if (!CppSourceCharacters.isBasic(unit) || "=/'()!<>-".indexOf(unit) >= 0) {
                continue;
            }
            final var source = new StringSource("unmatched.cpp", "??" + (char) unit);
            final var input = new SplicedSource(source);
            for (int i = 0; i < 3; i++) {
                final var mark = input.mark();
                assertEquals(source.text().charAt(i), input.advance());
                assertEquals(source.fragment(i, i + 1), input.fragmentFrom(mark));
            }
            assertEquals(-1, input.peek(0));
        }
        for (final String written : List.of("?", "??", "??x", "??а", "??😀", "???", "????")) {
            final var source = new StringSource("unmatched.cpp", written);
            final var logical = new SplicedSource(source).nextLine().orElseThrow();
            assertEquals(written, logical.text());
            for (int index = 0; index < written.length(); index++) {
                assertEquals(source.fragment(index, index + 1), logical.units().get(index));
            }
        }
        for (final String written : List.of("???=", "????=", "?????=")) {
            final var source = new StringSource("overlap.cpp", written);
            final var logical = new SplicedSource(source).nextLine().orElseThrow();
            assertEquals("?".repeat(written.length() - 3) + "#", logical.text());
            assertEquals(source.fragment(written.length() - 3, written.length()), logical.units().getLast());
            for (int index = 0; index < written.length() - 3; index++) {
                assertEquals(source.fragment(index, index + 1), logical.units().get(index));
            }
        }
    }

    @Test
    void splicingCannotRetroactivelyCreateTrigraphAndAdjacentQuestionsRemainTokens() {
        for (final String ending : List.of("\n", "\r\n", "\r")) {
            final var source = new StringSource("across.cpp", "?\\" + ending + "?=");
            final var line = new SplicedSource(source).nextLine().orElseThrow();
            assertEquals("??=", line.text());
            assertEquals(source.fragment(0, 1), line.units().getFirst());
            assertEquals(source.fragment(2 + ending.length(), 3 + ending.length()), line.units().get(1));
            final var tokens = CppLexer.lex(source);
            assertTrue(tokens.diagnostics().isEmpty());
            assertEquals(List.of(CppToken.Kind.QUESTION, CppToken.Kind.QUESTION, CppToken.Kind.ASSIGN, CppToken.Kind.EOF),
                tokens.tokens().stream().map(CppToken::kind).toList());
            assertEquals(List.of("?", "?", "=", ""), tokens.tokens().stream().map(CppToken::spelling).toList());
            assertEquals(line.units().get(1), tokens.tokens().get(1).fragment());
        }
        final var adjacent = new StringSource("adjacent.cpp", "??");
        final var tokens = CppLexer.lex(adjacent);
        assertTrue(tokens.diagnostics().isEmpty());
        assertEquals(List.of(CppToken.Kind.QUESTION, CppToken.Kind.QUESTION, CppToken.Kind.EOF),
            tokens.tokens().stream().map(CppToken::kind).toList());
        assertEquals(adjacent.fragment(0, 1), tokens.tokens().getFirst().fragment());
        assertEquals(adjacent.fragment(1, 2), tokens.tokens().get(1).fragment());
        final var macro = new StringSource("macro.cpp", "#define Q ??\nQ\n");
        final var expansion = CppPreprocessor.scan(macro).expansions().getFirst();
        assertEquals(List.of(CppToken.Kind.QUESTION, CppToken.Kind.QUESTION),
            expansion.tokens().stream().map(CppToken::kind).toList());
        assertEquals(List.of("?", "?"), expansion.tokens().stream().map(CppToken::spelling).toList());
        assertEquals(macro.fragment(13, 14), expansion.tokens().getFirst().fragment());
        assertEquals(expansion.tokens().getFirst().fragment(), expansion.tokens().get(1).fragment());
    }

    @Test
    void conditionalAndStringCorpusVectorsRetainTheirMeaning() throws Exception {
        final var corpus = new StringSource("t_2_3_3_001.cpp", Files.readString(Path.of(
            "specifications/cpp/03/tests/2.3-3/t_2_3_3_001.cpp")));
        final var corpusTokens = PreprocessingLexer.lex(corpus);
        assertTrue(corpusTokens.stream().anyMatch(token -> token.kind() == PreprocessingLexer.Kind.PUNCTUATOR && token.spelling().equals("?")));
        for (final String spelling : List.of("\"?\"", "'?'")) {
            final var token = corpusTokens.stream().filter(item -> item.spelling().equals(spelling)).findFirst().orElseThrow();
            assertEquals(spelling.startsWith("\"") ? PreprocessingLexer.Kind.STRING_LITERAL : PreprocessingLexer.Kind.CHARACTER_LITERAL, token.kind());
            assertEquals(spelling, corpus.text(token.fragment()));
        }
        try (var parser = new Parser(Language.CPP03)) {
            final var input = new StringSource("question.cpp", "int f() { return 1 ? 2 : 3; }\nchar* s() { return \"?\"; }");
            final var original = parser.parse(input);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var conditional = assertInstanceOf(Conditional.class, DirectiveLifecycleChecks.expression(graph, "f"));
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, conditional.condition()).value());
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, conditional.whenTrue()).value());
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, conditional.whenFalse()).value());
                assertEquals("?", assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "s")).value());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void validQuestionTokensCanProduceOnlyALaterGrammarErrorAndRecover() throws Exception {
        final var source = new StringSource("QuestionRecovery.cpp", Files.readString(
            Path.of("src/test/resources/fixtures/cpp/03/lexical/QuestionRecovery.cpp")));
        final var tokens = CppLexer.lex(source);
        assertTrue(tokens.diagnostics().isEmpty());
        final var questions = tokens.tokens().stream().filter(token -> token.kind() == CppToken.Kind.QUESTION).toList();
        assertEquals(2, questions.size());
        final int start = source.text().indexOf("??");
        assertEquals(source.fragment(start, start + 1), questions.getFirst().fragment());
        assertEquals(source.fragment(start + 1, start + 2), questions.getLast().fragment());
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse(source);
            for (final var graph : List.of(parsed, DirectiveLifecycleChecks.roundTrip(parsed))) {
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(1, reports.size());
                final var report = reports.getFirst();
                assertEquals(Diagnostic.Phase.SYNTAX, report.phase());
                assertEquals(Diagnostic.Severity.ERROR, report.severity());
                assertEquals("expectedToken", report.code());
                assertEquals(List.of("expression", "QUESTION"), report.parameters());
                assertEquals(new Position(1, 13, 12), report.fragment().orElseThrow().begin());
                assertEquals(7, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
            final var macro = parser.parse(new StringSource("conditional.cpp",
                "#define Q ?\nint f() { return 1 Q 2 : 3; }"));
            final var expression = assertInstanceOf(Conditional.class, DirectiveLifecycleChecks.expression(macro, "f"));
            assertEquals(1, assertInstanceOf(IntegerLiteral.class, expression.condition()).value());
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, expression.whenTrue()).value());
            assertEquals(3, assertInstanceOf(IntegerLiteral.class, expression.whenFalse()).value());
            assertTrue(DiagnosticCollector.collect(macro).isEmpty());
        }
    }
}
