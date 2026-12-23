/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

class PreprocessingLexerTest {
    @Test
    void distinguishesAdjacencyFromSpaceTabAndBlockComment() {
        for (final String gap : List.of("", " ", "\t", "/* gap */", "/* multi\nline */", "??/\r\n")) {
            final var source = new StringSource("#define F" + gap + "(x)");
            final var paren = PreprocessingLexer.lex(source).get(3);
            assertEquals("(", paren.spelling());
            assertEquals(!gap.isEmpty() && !gap.startsWith("??/"), paren.separated(), gap);
            assertFalse(paren.lineStart(), gap);
            assertEquals("(", source.text(paren.fragment()));
        }
    }

    @Test
    void lineCommentsEndAtRetainedNewline() {
        final var tokens = PreprocessingLexer.lex(new StringSource("x // ignored??/\r\n# also ignored\n\ty"));
        assertEquals(List.of("x", "y", ""), tokens.stream().map(PreprocessingLexer.Token::spelling).toList());
        assertTrue(tokens.get(1).separated());
        assertTrue(tokens.get(1).lineStart());
    }

    @Test
    void keepsLiteralBoundariesAndDirectiveSpelling() {
        final var source = new StringSource("#define F(x) x\n#define G /* gap */ (x)\n"
            + "const char *s = \"#not_a_directive\"; L'#' '\\''");
        final var tokens = PreprocessingLexer.lex(source);
        assertFalse(tokens.get(3).separated());
        assertTrue(tokens.get(10).separated());
        assertEquals(List.of("\"#not_a_directive\"", "L'#'", "'\\''"),
            tokens.stream().filter(token -> token.kind() == PreprocessingLexer.Kind.LITERAL)
                .map(PreprocessingLexer.Token::spelling).toList());
        assertEquals(2, tokens.stream().filter(token -> token.spelling().equals("#")).count());
    }

    @Test
    void recognizesPreprocessingNumbersAndLongestPunctuatorsWithPhysicalRanges() {
        final var source = new StringSource("16??/\nUL ## %:%: .5e-2 int");
        final var tokens = PreprocessingLexer.lex(source);
        assertEquals(List.of("16UL", "##", "%:%:", ".5e-2", "int", ""),
            tokens.stream().map(PreprocessingLexer.Token::spelling).toList());
        assertEquals(List.of("16??/\nUL", "##", "%:%:"), tokens.subList(0, 3).stream()
            .map(token -> source.text(token.fragment())).toList());
        assertEquals(PreprocessingLexer.Kind.NUMBER, tokens.getFirst().kind());
        assertEquals(PreprocessingLexer.Kind.IDENTIFIER, tokens.get(4).kind());
    }

    @Test
    void readsHeaderNamesOnlyAfterLineLeadingIncludeIntroducer() {
        final var tokens = PreprocessingLexer.lex(new StringSource(
            "%:include /*gap*/ <a/b.h>\n#include \"next.h\"\nx #include <ordinary.h>\n#include NAME\n"));
        assertEquals(List.of("<a/b.h>", "\"next.h\""),
            tokens.stream().filter(token -> token.kind() == PreprocessingLexer.Kind.HEADER_NAME)
                .map(PreprocessingLexer.Token::spelling).toList());
    }

    @Test
    void rollsBackIncompleteHeaderWithoutDroppingInput() {
        final var source = new StringSource("#include <part\r\n#include <next.h>");
        final var tokens = PreprocessingLexer.lex(source);
        assertEquals(List.of("#", "include", "<", "part", "#", "include", "<next.h>", ""),
            tokens.stream().map(PreprocessingLexer.Token::spelling).toList());
        assertEquals("<", source.text(tokens.get(2).fragment()));
        assertTrue(tokens.get(4).lineStart());
    }

    @Test
    void publicParserKeepsExistingSourceAndResultForOrdinarySyntax() {
        final var source = new StringSource("int f() { return 16; }");
        try (var parser = new Parser(Language.CPP03)) {
            final var root = (TranslationUnit) parser.parse(source).root();
            assertEquals("f", root.functions().getFirst().name());
            assertEquals(source.fragment(0, source.text().length()), root.fragment().orElseThrow());
        }
        // Preserve the integer candidate and recognize the complete four-unit alternative punctuator.
        final var tokens = CppLexer.lex(new StringSource("16UL %:%:")).tokens();
        assertEquals(List.of("16UL", "%:%:", ""), tokens.stream().map(CppToken::spelling).toList());
        assertEquals(List.of(CppToken.Kind.DECIMAL_INTEGER, CppToken.Kind.HASH_HASH, CppToken.Kind.EOF),
            tokens.stream().map(CppToken::kind).toList());
    }
}
