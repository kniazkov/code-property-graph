/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.Outcome;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.7/1", title = "The Null Directive")
class CppNullDirectiveStatementTest {
    @Test
    void ignoresLoneHashAndPreservesTheFollowingDeclaration() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse("#\nint main() { return 0; }");
            assertEquals(Outcome.NO_EFFECT, CppDirectiveStatementTest.occurrences(graph).getFirst().outcome());
            assertEquals("main", ((TranslationUnit) graph.root()).functions().getFirst().name());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }
}
