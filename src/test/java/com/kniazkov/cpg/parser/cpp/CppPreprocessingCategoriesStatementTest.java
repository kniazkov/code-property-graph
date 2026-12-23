/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.4/2", title = "Preprocessing Token Categories")
class CppPreprocessingCategoriesStatementTest {
    @Test
    void allSevenCategoriesAreDistinctAndWhitespaceOnlyOccursInsideQuotedOrHeaderNames() {
        final String text = "#include <a b.h>\nvalue 1 'a' \"text\" + @\tL' ' L\"a b\" /* gap */ name\n";
        final var source = new StringSource("categories.cpp", text);
        final var tokens = PreprocessingLexer.lex(source);
        final var kinds = List.of(PreprocessingLexer.Kind.PUNCTUATOR, PreprocessingLexer.Kind.IDENTIFIER,
            PreprocessingLexer.Kind.HEADER_NAME, PreprocessingLexer.Kind.IDENTIFIER, PreprocessingLexer.Kind.NUMBER,
            PreprocessingLexer.Kind.CHARACTER_LITERAL, PreprocessingLexer.Kind.STRING_LITERAL, PreprocessingLexer.Kind.PUNCTUATOR,
            PreprocessingLexer.Kind.OTHER, PreprocessingLexer.Kind.CHARACTER_LITERAL, PreprocessingLexer.Kind.STRING_LITERAL,
            PreprocessingLexer.Kind.IDENTIFIER, PreprocessingLexer.Kind.EOF);
        assertEquals(kinds, tokens.stream().map(PreprocessingLexer.Token::kind).toList());
        assertEquals(List.of("#", "include", "<a b.h>", "value", "1", "'a'", "\"text\"", "+", "@",
            "L' '", "L\"a b\"", "name", ""), tokens.stream().map(PreprocessingLexer.Token::spelling).toList());
        for (final var token : tokens) {
            assertEquals(token.spelling(), source.text(token.fragment()));
            if (token.spelling().contains(" ")) {
                assertTrue(token.kind() == PreprocessingLexer.Kind.HEADER_NAME || token.kind().literal());
            }
        }
        assertTrue(tokens.get(9).separated());
        assertTrue(tokens.get(11).separated());
    }

    @Test
    void directAndMacroGeneratedCategoriesShareOneConversionWithoutPrematureValueDecoding() {
        final String spelling = "int value 1 'a' L' ' \"text\" L\"a b\" + @ and %:%:";
        final var direct = new StringSource("plain.cpp", spelling);
        final var pp = PreprocessingLexer.lex(direct);
        final var ordinary = CppLexer.lex(direct);
        final var expected = List.of(CppToken.Kind.INT, CppToken.Kind.IDENTIFIER, CppToken.Kind.DECIMAL_INTEGER,
            CppToken.Kind.CHARACTER_LITERAL, CppToken.Kind.WIDE_CHARACTER_LITERAL, CppToken.Kind.STRING_LITERAL,
            CppToken.Kind.WIDE_STRING_LITERAL, CppToken.Kind.PLUS, CppToken.Kind.INVALID,
            CppToken.Kind.AND_AND, CppToken.Kind.HASH_HASH, CppToken.Kind.EOF);
        assertEquals(expected, ordinary.tokens().stream().map(CppToken::kind).toList());
        for (int i = 0; i < pp.size(); i++) {
            assertEquals(pp.get(i).spelling(), ordinary.tokens().get(i).spelling());
            assertEquals(pp.get(i).fragment(), ordinary.tokens().get(i).fragment());
        }
        final var macro = new StringSource("replacement.cpp", "#define VALUES int value 1 'a' L' ' \"text\" L\"a b\" + @ and\nVALUES\n");
        final var scan = CppPreprocessor.scan(macro);
        assertTrue(scan.reports().isEmpty());
        final var expansion = scan.expansions().getFirst();
        assertEquals(expected.subList(0, 10), expansion.tokens().stream().map(CppToken::kind).toList());
        assertEquals(ordinary.tokens().subList(0, 10).stream().map(CppToken::spelling).toList(),
            expansion.tokens().stream().map(CppToken::spelling).toList());
        assertTrue(expansion.tokens().stream().allMatch(t -> macro.text(t.fragment()).equals("VALUES")));
        for (int i = 0; i < expansion.emissions().size(); i++) {
            assertEquals(expansion.tokens().get(i).spelling(),
                macro.text(expansion.emissions().get(i).written().range()));
        }
    }

    @Test
    void loneQuotesAreUndefinedCatchAllTokensAndRecoveryDoesNotConsumeFollowingLine() {
        for (final String quote : List.of("'", "\"")) {
            final var source = new StringSource("lone.cpp", quote + "\nname");
            final var pp = PreprocessingLexer.lex(source);
            assertEquals(List.of(PreprocessingLexer.Kind.OTHER, PreprocessingLexer.Kind.IDENTIFIER,
                PreprocessingLexer.Kind.EOF), pp.stream().map(PreprocessingLexer.Token::kind).toList());
            assertEquals(source.fragment(0, 1), pp.getFirst().fragment());
            final var ordinary = CppLexer.lex(source);
            assertEquals(List.of(CppToken.Kind.INVALID, CppToken.Kind.IDENTIFIER, CppToken.Kind.EOF),
                ordinary.tokens().stream().map(CppToken::kind).toList());
            assertEquals(1, ordinary.diagnostics().size());
            assertEquals(source.fragment(0, 1), ordinary.diagnostics().getFirst().fragment());
            assertEquals(quote.equals("'") ? CppLexer.ErrorKind.UNTERMINATED_CHARACTER_LITERAL
                : CppLexer.ErrorKind.UNTERMINATED_STRING_LITERAL, ordinary.diagnostics().getFirst().kind());
            assertEquals("name", ordinary.tokens().get(1).spelling());
        }
    }
}
