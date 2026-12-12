/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Continue;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.PreIncrement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "6.5.3/1", title = "The for Statement", missing = {
    "Check iteration equivalence, declaration scope and continue targeting the iteration step."
})
class CppForGrammarStatementTest {

    @Test
    void keepsInitConditionStepAndContinueInTheWrittenTree() {
        final var source = CppControlStatementTest.source("for (int i = 0; i < 5; ++i) { if (i == 2) continue; }");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var loop = assertInstanceOf(For.class, CppDeclarationTest.statements(parser.parse(source)).getFirst());
            assertInstanceOf(Declaration.class, loop.initializer().orElseThrow());
            assertTrue(loop.condition().isPresent());
            assertInstanceOf(PreIncrement.class, loop.step().orElseThrow());
            final var block = assertInstanceOf(Block.class, loop.body());
            assertInstanceOf(Continue.class, assertInstanceOf(If.class, block.statements().getFirst()).thenBranch());
        }
    }
}
