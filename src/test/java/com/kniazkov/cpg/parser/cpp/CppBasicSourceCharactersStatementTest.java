/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.2/1", title = "Basic Source Character Set")
class CppBasicSourceCharactersStatementTest {

    @Test
    void exact96MembersAndPhysicalIdentityForEachBasicCharacter() {
        final Set<Integer> omitted = Set.of((int) '$', (int) '@', (int) '`');
        final List<Integer> expected = IntStream.rangeClosed(0, 127)
            .filter(unit -> unit >= 32 && unit <= 126 && !omitted.contains(unit) || unit >= 9 && unit <= 12)
            .boxed().toList();
        assertEquals(96, expected.size());
        assertEquals(91, expected.stream().filter(unit -> unit > 32).count());
        assertEquals(expected, IntStream.rangeClosed(0, 127).filter(CppSourceCharacters::isBasic).boxed().toList());
        for (final int character : expected) {
            final var source = new StringSource("basic.cpp", Character.toString(character));
            final var input = new SplicedSource(source);
            final var mark = input.mark();
            assertEquals(character, input.peek(0));
            assertEquals(character, input.advance());
            assertEquals(source.fragment(0, 1), input.fragmentFrom(mark));
            assertEquals(-1, input.peek(0));
        }
        for (final int excluded : List.of(-1, 13, 127, 0x0430, 0x1f600, 0xffff, 0x110000)) {
            assertFalse(CppSourceCharacters.isBasic(excluded));
        }
    }

    @Test
    void alphabetDigitsAndPunctuationMatchCorpusPhaseThreeVectors() throws Exception {
        final var source = new StringSource("alphabet.cpp", "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ_ 0123456789");
        final var tokens = PreprocessingLexer.lex(source);
        assertEquals(List.of("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ_", "0123456789", ""),
            tokens.stream().map(PreprocessingLexer.Token::spelling).toList());
        assertEquals(List.of(PreprocessingLexer.Kind.IDENTIFIER, PreprocessingLexer.Kind.NUMBER, PreprocessingLexer.Kind.EOF),
            tokens.stream().map(PreprocessingLexer.Token::kind).toList());
        final var ordinary = CppLexer.lex(source);
        assertTrue(ordinary.diagnostics().isEmpty());
        assertEquals(CppToken.Kind.IDENTIFIER, ordinary.tokens().getFirst().kind());
        assertEquals(CppToken.Kind.DECIMAL_INTEGER, ordinary.tokens().get(1).kind());
        assertEquals(source.fragment(0, 53), ordinary.tokens().getFirst().fragment());
        assertEquals(source.fragment(54, 64), ordinary.tokens().get(1).fragment());
        // A lexical digit sequence is not a promise that a later literal grammar accepts it.
        final String punctuation = "{}[]#()<>%:;.?*+-/^&|~!=,";
        for (final char character : punctuation.toCharArray()) {
            final var one = new StringSource("punctuation.cpp", Character.toString(character));
            final var token = PreprocessingLexer.lex(one).getFirst();
            assertEquals(PreprocessingLexer.Kind.PUNCTUATOR, token.kind(), one.text());
            assertEquals(one.text(), token.spelling());
            assertEquals(one.fragment(0, 1), token.fragment());
            final var direct = CppLexer.lex(one);
            assertTrue(direct.diagnostics().isEmpty(), one.text());
            assertEquals(one.text(), direct.tokens().getFirst().spelling());
        }
        // Quotes and backslash are basic characters too, but have their own lexical roles.
        final var quoted = new StringSource("quotes.cpp", "\"\\\\\" '?' _");
        final var literals = PreprocessingLexer.lex(quoted);
        assertEquals(List.of("\"\\\\\"", "'?'", "_", ""), literals.stream().map(PreprocessingLexer.Token::spelling).toList());
        assertEquals(List.of(PreprocessingLexer.Kind.STRING_LITERAL, PreprocessingLexer.Kind.CHARACTER_LITERAL,
            PreprocessingLexer.Kind.IDENTIFIER, PreprocessingLexer.Kind.EOF), literals.stream().map(PreprocessingLexer.Token::kind).toList());

        final var corpus = new StringSource("t_2_2_1_001.cpp", Files.readString(Path.of(
            "specifications/cpp/03/tests/2.2-1/t_2_2_1_001.cpp")));
        final var literal = PreprocessingLexer.lex(corpus).stream().filter(token -> token.spelling().startsWith("\"abcXYZ"))
            .findFirst().orElseThrow();
        assertEquals(PreprocessingLexer.Kind.STRING_LITERAL, literal.kind());
        assertEquals("\"abcXYZ019_{}[]#()<>%:;.?*+-/&|!=\"", literal.spelling());
        assertEquals(literal.spelling(), corpus.text(literal.fragment()));
        assertTrue(literal.spelling().chars().allMatch(CppSourceCharacters::isBasic));
    }

    @Test
    void whitespaceAndUnicodeCommentKeepPhysicalUtf16Coordinates() throws Exception {
        final var source = new StringSource("unicode.cpp", " \t\u000b\f\n\t/*а😀b*/ int f() { return 16; }");
        final var tokens = CppLexer.lex(source);
        assertTrue(tokens.diagnostics().isEmpty());
        final var integer = tokens.tokens().stream().filter(token -> token.spelling().equals("16")).findFirst().orElseThrow();
        assertEquals(new Position(2, 28, 32), integer.fragment().begin());
        assertEquals(new Position(2, 30, 34), integer.fragment().end());
        assertEquals("16", source.text(integer.fragment()));
        assertEquals(4, "а😀b".length());
        assertEquals(3, "а😀b".codePointCount(0, 4));
        final var phaseThree = PreprocessingLexer.scan(source);
        assertEquals(integer.fragment(), phaseThree.tokens().stream().filter(token -> token.spelling().equals("16"))
            .findFirst().orElseThrow().fragment());
        assertEquals(List.of("\u000b", "\f"), phaseThree.forbiddenWhitespace().stream().map(source::text).toList());
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var value = DirectiveLifecycleChecks.value(graph, "f");
            assertEquals(16, value.value());
            assertEquals(integer.fragment(), value.fragment().orElseThrow());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var restored = DirectiveLifecycleChecks.roundTrip(graph);
            final IntegerLiteral restoredValue = DirectiveLifecycleChecks.value(restored, "f");
            assertEquals(16, restoredValue.value());
            assertEquals(integer.fragment().begin(), restoredValue.fragment().orElseThrow().begin());
            assertEquals(integer.fragment().end(), restoredValue.fragment().orElseThrow().end());
        }
    }
}
