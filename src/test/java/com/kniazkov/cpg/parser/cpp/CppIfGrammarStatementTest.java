/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.If;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "6.4.1/1", title = "The if Statement", missing = {
    "Check that the condition selects the corresponding runtime branch."
})
class CppIfGrammarStatementTest {

    @Test
    void attachesDanglingElseToTheNearestUnmatchedIf() {
        final var source = CppControlStatementTest.source("if (x) if (y) work(); else stop();");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var outer = assertInstanceOf(If.class,
                CppDeclarationTest.statements(parser.parse(source)).getFirst());
            assertTrue(outer.elseBranch().isEmpty());
            final var inner = assertInstanceOf(If.class, outer.thenBranch());
            assertInstanceOf(ExpressionStatement.class, inner.elseBranch().orElseThrow());
        }
    }
}
