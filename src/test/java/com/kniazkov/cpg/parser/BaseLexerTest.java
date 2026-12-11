/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BaseLexerTest {

    @Test
    void scansWithUnrelatedTokenAndTriviaRules() {
        final StringSource source = new StringSource("ab = == #ignored! \uD83D\uDE42 end");
        final List<SampleToken> tokens = new SampleLexer(source).scanTokens();
        assertEquals(List.of(
            new SampleToken("ab", source.fragment(0, 2)),
            new SampleToken("=", source.fragment(3, 4)),
            new SampleToken("==", source.fragment(5, 7)),
            new SampleToken("\uD83D\uDE42", source.fragment(18, 20)),
            new SampleToken("end", source.fragment(21, 24)),
            new SampleToken("", source.fragment(24, 24))), tokens);
        assertThrows(UnsupportedOperationException.class, tokens::clear);
    }

    @Test
    void leavesLanguageSpecificTransformationsOutOfTheDefaultInput() {
        final StringSource source = new StringSource("a\\\r\nb #unterminated");
        assertEquals(List.of(
            new SampleToken("a", source.fragment(0, 1)),
            new SampleToken("\\", source.fragment(1, 2)),
            new SampleToken("b", source.fragment(4, 5)),
            new SampleToken("", source.fragment(source.text().length(), source.text().length()))),
            new SampleLexer(source).scanTokens());
    }

    private record SampleToken(String spelling, Fragment fragment) {
    }

    private static final class SampleLexer extends BaseLexer<SampleToken> {

        private static final Set<String> OPERATORS = Set.of("=", "==");

        SampleLexer(final StringSource source) {
            super(source);
        }

        @Override
        protected void skipTrivia() {
            skipWhile(Character::isWhitespace);
            while (peek() == '#') {
                advance();
                skipThrough("!");
                skipWhile(Character::isWhitespace);
            }
        }

        @Override
        protected SampleToken readToken() {
            final SourceCursor.Mark start = mark();
            final String operator = readLongest(OPERATORS, 2);
            final String spelling = operator.isEmpty()
                ? Character.isLetter(peek()) ? readWhile(Character::isLetter) : readCharacter()
                : operator;
            return new SampleToken(spelling, fragmentFrom(start));
        }

        @Override
        protected SampleToken endToken() {
            return new SampleToken("", fragmentFrom(mark()));
        }
    }
}
