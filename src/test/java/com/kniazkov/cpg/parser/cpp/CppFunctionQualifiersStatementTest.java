/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.5/4", title = "Function cv-Qualifiers", missing = {
    "Check static members, pointer-to-member and typedef contexts, and computed function types."
})
class CppFunctionQualifiersStatementTest {

    @Test
    void memberConstIsSeparateFromTheResultAndNotAvailableToAFreeFunction() {
        final var header = CppParser.parseFunctionHeader(CppLexer.lex(new StringSource("int f() const")));
        assertEquals("int", header.returnType());
        assertTrue(header.methodConst());
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var source = new StringSource("int f() const;");
            assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(source)));
            final var unit = (com.kniazkov.cpg.tree.TranslationUnit) parser.parse(source).root();
            assertTrue(unit.functions().isEmpty());
            assertTrue(unit.declarations().getFirst() instanceof com.kniazkov.cpg.tree.ErrorDeclaration);
        }
    }
}
