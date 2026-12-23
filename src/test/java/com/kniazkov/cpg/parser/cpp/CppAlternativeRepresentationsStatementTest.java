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

@Statement(corpus = "cpp/03", id = "2.5/1", title = "Alternative Token Representations")
class CppAlternativeRepresentationsStatementTest {
    @Test
    void everyAlternativeIsOnePreprocessingTokenAndOnePrimaryOrdinaryKind() {
        assertEquals(17, CppAlternativeTokenCases.PAIRS.size());
        for (final var pair : CppAlternativeTokenCases.PAIRS) {
            for (final String spelling : List.of(pair.alternative(), pair.primary())) {
                final var source = new StringSource("pair.cpp", spelling);
                final var pp = PreprocessingLexer.lex(source);
                assertEquals(2, pp.size());
                assertEquals(PreprocessingLexer.Kind.PUNCTUATOR, pp.getFirst().kind());
                assertEquals(spelling, pp.getFirst().spelling());
                final var ordinary = CppLexer.lex(source);
                assertTrue(ordinary.diagnostics().isEmpty());
                assertEquals(2, ordinary.tokens().size());
                final var token = ordinary.tokens().getFirst();
                assertEquals(pair.kind(), token.kind());
                assertEquals(spelling, token.spelling());
                assertEquals(source.fragment(0, spelling.length()), token.fragment());
                assertEquals(pp.getFirst().fragment(), token.fragment());
                final var projected = CppLexer.replacementToken(spelling, false, source.fragment(0, spelling.length()));
                assertEquals(token, projected);
            }
        }
    }

    @Test
    void corpusBracketAndBraceVectorsAndLongestDigraphBoundary() {
        final var source = new StringSource("digraph.cpp", "values<:1:> <% %> %:%:%: andvalue a/**/and/**/b");
        final var ordinary = CppLexer.lex(source);
        assertTrue(ordinary.diagnostics().isEmpty());
        assertEquals(List.of("values", "<:", "1", ":>", "<%", "%>", "%:%:", "%:", "andvalue", "a", "and", "b", ""),
            ordinary.tokens().stream().map(CppToken::spelling).toList());
        assertEquals(List.of(CppToken.Kind.IDENTIFIER, CppToken.Kind.LEFT_BRACKET, CppToken.Kind.DECIMAL_INTEGER,
            CppToken.Kind.RIGHT_BRACKET, CppToken.Kind.LEFT_BRACE, CppToken.Kind.RIGHT_BRACE, CppToken.Kind.HASH_HASH,
            CppToken.Kind.HASH, CppToken.Kind.IDENTIFIER, CppToken.Kind.IDENTIFIER, CppToken.Kind.AND_AND,
            CppToken.Kind.IDENTIFIER, CppToken.Kind.EOF), ordinary.tokens().stream().map(CppToken::kind).toList());
        for (final var token : ordinary.tokens()) {
            assertEquals(token.spelling(), source.text(token.fragment()));
        }
        assertEquals(ordinary.tokens().stream().map(CppToken::spelling).toList(),
            PreprocessingLexer.lex(source).stream().map(PreprocessingLexer.Token::spelling).toList());
    }
}
