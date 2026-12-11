/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.1/1", title = "Phases of Translation", missing = {
    "Check physical source character mapping and trigraph replacement.",
    "Check production of the full preprocessing token and whitespace stream.",
    "Check directives, macro expansion and execution character set conversion.",
    "Check string concatenation, full token classification and program analysis.",
    "Check template instantiation and linking."
})
class CppTranslationPhasesTest {

    @Test
    void splicesBeforeMatchingWhileKeepingPhysicalIdentifierRange() {
        for (String newline : List.of("\n", "\r\n", "\r")) {
            final StringSource source = new StringSource("Co\\" + newline + "unter\\\n ;");
            final CppLexer.Result result = CppLexer.lex(source);
            final CppToken identifier = result.tokens().getFirst();
            assertEquals(List.of(CppToken.Kind.IDENTIFIER, CppToken.Kind.SEMICOLON, CppToken.Kind.EOF),
                result.tokens().stream().map(CppToken::kind).toList());
            assertEquals("Counter", identifier.spelling());
            assertEquals("Co\\" + newline + "unter", source.text(identifier.fragment()));
            assertEquals(new Position(1, 1, 0), identifier.fragment().begin());
            assertEquals(new Position(2, 6, 8 + newline.length()), identifier.fragment().end());
            assertEquals(new Position(3, 2, 11 + newline.length()), result.tokens().get(1).fragment().begin());
            assertTrue(result.diagnostics().isEmpty());
        }
    }

    @Test
    void splicesBeforeChoosingCommentBoundariesAndLongestOperators() {
        final StringSource source = new StringSource("i\\\nnt /\\\n/ hidden\\\nstill hidden\nx +\\\r\n= 1;");
        final CppLexer.Result result = CppLexer.lex(source);
        assertEquals(List.of("int", "x", "+=", "1", ";", ""),
            result.tokens().stream().map(CppToken::spelling).toList());
        assertEquals(CppToken.Kind.INT, result.tokens().getFirst().kind());
        final CppToken operator = result.tokens().get(2);
        assertEquals(CppToken.Kind.PLUS_ASSIGN, operator.kind());
        assertEquals("+\\\r\n=", source.text(operator.fragment()));
        assertEquals(5, result.tokens().get(1).fragment().begin().line());
        assertTrue(result.diagnostics().isEmpty());
    }
}
