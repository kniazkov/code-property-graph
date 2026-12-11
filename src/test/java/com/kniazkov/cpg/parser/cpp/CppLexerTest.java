/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppLexerTest {

    @Test
    void tokenizesCounterWithExactOriginalRanges() {
        assertTokens("""
            class Counter {
                int value;
            public:
                Counter() : value(0) {}

                void add(int n) {
                    if (n > 0)
                        value += n;
                }

                int get() const { return value; }
            };

            int main() {
                Counter c;
                for (int i = -1; i <= 3; ++i)
                    c.add(i);
                return c.get();
            }
            """, """
            CLASS:class IDENTIFIER:Counter LEFT_BRACE:{
            INT:int IDENTIFIER:value SEMICOLON:;
            PUBLIC:public COLON::
            IDENTIFIER:Counter LEFT_PAREN:( RIGHT_PAREN:) COLON:: IDENTIFIER:value
            LEFT_PAREN:( DECIMAL_INTEGER:0 RIGHT_PAREN:) LEFT_BRACE:{ RIGHT_BRACE:}
            VOID:void IDENTIFIER:add LEFT_PAREN:( INT:int IDENTIFIER:n RIGHT_PAREN:) LEFT_BRACE:{
            IF:if LEFT_PAREN:( IDENTIFIER:n GREATER:> DECIMAL_INTEGER:0 RIGHT_PAREN:)
            IDENTIFIER:value PLUS_ASSIGN:+= IDENTIFIER:n SEMICOLON:; RIGHT_BRACE:}
            INT:int IDENTIFIER:get LEFT_PAREN:( RIGHT_PAREN:) CONST:const LEFT_BRACE:{
            RETURN:return IDENTIFIER:value SEMICOLON:; RIGHT_BRACE:} RIGHT_BRACE:} SEMICOLON:;
            INT:int IDENTIFIER:main LEFT_PAREN:( RIGHT_PAREN:) LEFT_BRACE:{
            IDENTIFIER:Counter IDENTIFIER:c SEMICOLON:;
            FOR:for LEFT_PAREN:( INT:int IDENTIFIER:i ASSIGN:= MINUS:- DECIMAL_INTEGER:1 SEMICOLON:;
            IDENTIFIER:i LESS_EQUAL:<= DECIMAL_INTEGER:3 SEMICOLON:; INCREMENT:++ IDENTIFIER:i RIGHT_PAREN:)
            IDENTIFIER:c DOT:. IDENTIFIER:add LEFT_PAREN:( IDENTIFIER:i RIGHT_PAREN:) SEMICOLON:;
            RETURN:return IDENTIFIER:c DOT:. IDENTIFIER:get LEFT_PAREN:( RIGHT_PAREN:) SEMICOLON:; RIGHT_BRACE:}
            """);
    }

    @Test
    void preservesTokensInIncompleteAndAmbiguousInputs() {
        assertTokens("1 + * 2", "DECIMAL_INTEGER:1 PLUS:+ STAR:* DECIMAL_INTEGER:2");
        assertTokens("T * x;", "IDENTIFIER:T STAR:* IDENTIFIER:x SEMICOLON:;");
    }

    @Test
    void keepsMinusSeparateAndPrefersLongPunctuators() {
        assertTokens("-1 ++ += <= == && || -> >>= ... ->* # ## _x9 int int2",
            """
            MINUS:- DECIMAL_INTEGER:1 INCREMENT:++ PLUS_ASSIGN:+= LESS_EQUAL:<= EQUAL:==
            AND_AND:&& OR_OR:|| ARROW:-> RIGHT_SHIFT_ASSIGN:>>= ELLIPSIS:... ARROW_STAR:->*
            HASH:# HASH_HASH:## IDENTIFIER:_x9 INT:int IDENTIFIER:int2
            """);
    }

    @Test
    void skipsWhitespaceAndCommentsWithoutShiftingCoordinatesOrJoiningTokens() {
        final StringSource source = new StringSource("coordinate.cpp", "\tint/*a\r\nb*/x;// a\ry");
        final CppLexer.Result result = CppLexer.lex(source);
        assertEquals(List.of("int", "x", ";", "y", ""), result.tokens().stream().map(CppToken::spelling).toList());
        assertEquals(List.of(new Position(1, 2, 1), new Position(2, 4, 12), new Position(2, 5, 13),
            new Position(3, 1, 19), new Position(3, 2, 20)),
            result.tokens().stream().map(token -> token.fragment().begin()).toList());
        assertTrue(result.diagnostics().isEmpty());
    }

    @Test
    void localizesErrorsAndStillEmitsEof() {
        final StringSource source = new StringSource("x@\uD83D\uDE00y /* unclosed\\\n");
        final CppLexer.Result result = CppLexer.lex(source);
        assertEquals(List.of("x", "@", "\uD83D\uDE00", "y", ""),
            result.tokens().stream().map(CppToken::spelling).toList());
        assertEquals(List.of(CppToken.Kind.IDENTIFIER, CppToken.Kind.INVALID, CppToken.Kind.INVALID,
            CppToken.Kind.IDENTIFIER, CppToken.Kind.EOF),
            result.tokens().stream().map(CppToken::kind).toList());
        assertEquals(List.of(
            new CppLexer.Diagnostic(CppLexer.ErrorKind.UNKNOWN_SYMBOL, source.fragment(1, 2)),
            new CppLexer.Diagnostic(CppLexer.ErrorKind.UNKNOWN_SYMBOL, source.fragment(2, 4)),
            new CppLexer.Diagnostic(CppLexer.ErrorKind.UNTERMINATED_BLOCK_COMMENT,
                source.fragment(6, source.text().length()))
        ), result.diagnostics());
        assertEquals(source.fragment(source.text().length(), source.text().length()),
            result.tokens().getLast().fragment());
    }

    @Test
    void emptyAndSplicedEmptySourcesHaveOnePhysicalEof() {
        for (String text : List.of("", "\\\r\n")) {
            final StringSource source = new StringSource(text);
            final CppLexer.Result result = CppLexer.lex(source);
            assertEquals(List.of(new CppToken(CppToken.Kind.EOF, "", source.fragment(text.length(), text.length()))),
                result.tokens());
            assertTrue(result.diagnostics().isEmpty());
            assertThrows(UnsupportedOperationException.class, () -> result.tokens().clear());
        }
    }

    private static void assertTokens(final String text, final String expected) {
        final StringSource source = new StringSource("test.cpp", text);
        final CppLexer.Result result = CppLexer.lex(source);
        final String[] entries = expected.strip().split("\\s+");
        assertTrue(result.diagnostics().isEmpty());
        assertEquals(entries.length + 1, result.tokens().size());
        int end = 0;
        for (int index = 0; index < entries.length; index++) {
            final String[] entry = entries[index].split(":", 2);
            final CppToken token = result.tokens().get(index);
            final int begin = text.indexOf(entry[1], end);
            assertTrue(begin >= end, "missing expected spelling: " + entry[1]);
            assertTrue(text.substring(end, begin).isBlank(), "unexpected input before " + entry[1]);
            end = begin + entry[1].length();
            assertEquals(CppToken.Kind.valueOf(entry[0]), token.kind());
            assertEquals(entry[1], token.spelling());
            assertSame(source, token.fragment().source());
            assertEquals(source.fragment(begin, end), token.fragment());
        }
        assertTrue(text.substring(end).isBlank());
        assertEquals(new CppToken(CppToken.Kind.EOF, "", source.fragment(text.length(), text.length())),
            result.tokens().getLast());
    }
}
