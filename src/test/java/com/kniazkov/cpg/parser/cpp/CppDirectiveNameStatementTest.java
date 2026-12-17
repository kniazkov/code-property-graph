/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.Outcome;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/7", title = "Identifier After # at Directive Position", missing = {
    "T1: Register a macro named define and verify define remains the directive keyword."
})
class CppDirectiveNameStatementTest {
    @Test
    void doesNotInterpretAnIdentifierAsAnotherDirective() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var found = CppDirectiveStatementTest.occurrences(parser.parse("#define NAME define\n#NAME x\n"));
            assertEquals("define", found.getFirst().name());
            assertEquals(Outcome.DEFERRED, found.getFirst().outcome());
            assertEquals("NAME", found.getLast().name());
            assertEquals(Outcome.UNSUPPORTED_DIRECTIVE, found.getLast().outcome());
        }
    }
}
