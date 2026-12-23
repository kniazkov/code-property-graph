/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.12/1", title = "Operators and Punctuators")
class CppOperatorPunctuatorStatementTest {
    // Original [lex.operators] primary inventory, independent of the implementation enum.
    private static final String SPELLINGS =
        "{ } [ ] # ## ( ) ; : ... new delete ? :: . .* + - * / % ^ & | ~ ! = < > "
        + "+= -= *= /= %= ^= &= |= << >> >>= <<= == != <= >= && || ++ -- , ->* ->";
    private static final List<CppToken.Kind> KINDS = List.of(
        CppToken.Kind.LEFT_BRACE, CppToken.Kind.RIGHT_BRACE, CppToken.Kind.LEFT_BRACKET, CppToken.Kind.RIGHT_BRACKET,
        CppToken.Kind.HASH, CppToken.Kind.HASH_HASH, CppToken.Kind.LEFT_PAREN, CppToken.Kind.RIGHT_PAREN,
        CppToken.Kind.SEMICOLON, CppToken.Kind.COLON, CppToken.Kind.ELLIPSIS, CppToken.Kind.NEW, CppToken.Kind.DELETE,
        CppToken.Kind.QUESTION, CppToken.Kind.SCOPE, CppToken.Kind.DOT, CppToken.Kind.DOT_STAR,
        CppToken.Kind.PLUS, CppToken.Kind.MINUS, CppToken.Kind.STAR, CppToken.Kind.SLASH, CppToken.Kind.PERCENT,
        CppToken.Kind.CARET, CppToken.Kind.AMPERSAND, CppToken.Kind.PIPE, CppToken.Kind.TILDE, CppToken.Kind.NOT,
        CppToken.Kind.ASSIGN, CppToken.Kind.LESS, CppToken.Kind.GREATER,
        CppToken.Kind.PLUS_ASSIGN, CppToken.Kind.MINUS_ASSIGN, CppToken.Kind.STAR_ASSIGN, CppToken.Kind.SLASH_ASSIGN,
        CppToken.Kind.PERCENT_ASSIGN, CppToken.Kind.CARET_ASSIGN, CppToken.Kind.AMPERSAND_ASSIGN, CppToken.Kind.PIPE_ASSIGN,
        CppToken.Kind.LEFT_SHIFT, CppToken.Kind.RIGHT_SHIFT, CppToken.Kind.RIGHT_SHIFT_ASSIGN,
        CppToken.Kind.LEFT_SHIFT_ASSIGN, CppToken.Kind.EQUAL, CppToken.Kind.NOT_EQUAL,
        CppToken.Kind.LESS_EQUAL, CppToken.Kind.GREATER_EQUAL, CppToken.Kind.AND_AND, CppToken.Kind.OR_OR,
        CppToken.Kind.INCREMENT, CppToken.Kind.DECREMENT, CppToken.Kind.COMMA, CppToken.Kind.ARROW_STAR, CppToken.Kind.ARROW);

    @Test
    void fullLexicalInventoryGivesOneTokenPerWrittenOperatorOrPunctuator() {
        final var spellings = new ArrayList<>(List.of(SPELLINGS.split(" ")));
        final var kinds = new ArrayList<>(KINDS);
        CppAlternativeTokenCases.PAIRS.forEach(pair -> {
            spellings.add(pair.alternative());
            kinds.add(pair.kind());
        });
        final var source = new StringSource("inventory.cpp", String.join(" ", spellings));
        final var pp = PreprocessingLexer.lex(source);
        final var ordinary = CppLexer.lex(source);
        assertTrue(ordinary.diagnostics().isEmpty());
        assertEquals(spellings.size() + 1, ordinary.tokens().size());
        assertEquals(spellings.size() + 1, pp.size());
        assertEquals(70, spellings.size());
        for (int index = 0; index < spellings.size(); index++) {
            final String spelling = spellings.get(index);
            // new/delete are keywords in phase seven but can be ordinary macro names during preprocessing.
            assertEquals(spelling.equals("new") || spelling.equals("delete") ? PreprocessingLexer.Kind.IDENTIFIER
                : PreprocessingLexer.Kind.PUNCTUATOR, pp.get(index).kind(), spelling);
            final var token = ordinary.tokens().get(index);
            assertEquals(kinds.get(index), token.kind(), spelling);
            assertEquals(spelling, token.spelling());
            assertEquals(pp.get(index).fragment(), token.fragment());
            assertEquals(spelling, source.text(token.fragment()));
        }
    }

    @Test
    void macroReplacementConvertsEachRepresentationWithoutRelexingItsBoundary() {
        final var spellings = new ArrayList<>(List.of(SPELLINGS.split(" ")));
        final var kinds = new ArrayList<>(KINDS);
        CppAlternativeTokenCases.PAIRS.forEach(pair -> {
            spellings.add(pair.alternative());
            kinds.add(pair.kind());
        });
        // A standalone replacement ## (or %:%:) is invalid placement, so produce it by valid pasting.
        final var text = new StringBuilder("#define JOIN(a,b) a##b\n");
        for (int index = 0; index < spellings.size(); index++) {
            final String word = spellings.get(index);
            if (!word.equals("##") && !word.equals("%:%:")) {
                text.append("#define K").append(index).append(' ').append(word).append('\n');
            }
        }
        for (int index = 0; index < spellings.size(); index++) {
            final String word = spellings.get(index);
            text.append(word.equals("##") ? "JOIN(#,#)" : word.equals("%:%:") ? "JOIN(%:,%:)" : "K" + index)
                .append(' ');
        }
        text.append('\n');
        final var source = new StringSource("inventory-macros.cpp", text.toString());
        final var result = CppPreprocessor.scan(source);
        assertTrue(result.reports().isEmpty(), result.reports().toString());
        assertEquals(spellings.size(), result.expansions().size());
        for (int index = 0; index < spellings.size(); index++) {
            final var expansion = result.expansions().get(index);
            final var token = expansion.tokens().getFirst();
            assertEquals(1, expansion.tokens().size());
            assertEquals(kinds.get(index), token.kind(), spellings.get(index));
            assertEquals(spellings.get(index), token.spelling());
            assertEquals(expansion.invocation(), token.fragment());
            final String word = spellings.get(index);
            assertEquals(word.equals("##") ? "JOIN(#,#)" : word.equals("%:%:") ? "JOIN(%:,%:)" : "K" + index,
                source.text(token.fragment()));
        }
    }
}
