/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.Outcome;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16/2", title = "White Space Inside a Directive")
class CppDirectiveWhitespaceStatementTest {
    @Test
    void acceptsSpacedDefineAndRejectsVerticalTabOnlyInsideDirective() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse("#  define\t VALUE /*gap*/ 4\n#\u000bdefine VALUE 5\nint tail() {}");
            final var found = CppDirectiveStatementTest.occurrences(graph);
            assertEquals(Outcome.MACRO_DEFINED, found.getFirst().outcome());
            assertEquals(Outcome.INVALID_WHITESPACE, found.getLast().outcome());
            final var errors = DiagnosticCollector.collect(graph);
            assertEquals(1, errors.size());
            assertEquals(Diagnostic.Phase.PREPROCESSING, errors.getFirst().phase());
            assertEquals(Diagnostic.Severity.ERROR, errors.getFirst().severity());
            assertEquals(2, errors.getFirst().fragment().orElseThrow().begin().line());
            assertEquals(2, errors.getFirst().fragment().orElseThrow().begin().column());
            assertEquals("tail", ((TranslationUnit) graph.root()).functions().getFirst().name());
        }
    }
}
