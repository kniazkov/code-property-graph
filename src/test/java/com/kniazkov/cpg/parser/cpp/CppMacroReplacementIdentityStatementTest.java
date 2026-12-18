/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/1", title = "Identical Replacement Lists", missing = {
    "Check token separation across a function-like invocation and its expanded replacement."
})
class CppMacroReplacementIdentityStatementTest {
    @Test
    void comparesPreExpansionSpellingOrderCountAndGapPositions() {
        final var text = "#define VALUE 1 + 2\n#define VALUE   1/*gap*/+    2\n"
            + "#define VALUE 1+ 2\n#define VALUE 01+ 2\n#define VALUE 2+ 01\n#define VALUE 2\n";
        final var result = CppPreprocessor.scan(new StringSource(text));
        assertEquals(List.of(3, 4, 5, 6), result.reports().stream()
            .map(item -> item.occurrence().range().begin().line()).toList());
        assertEquals(List.of(Diagnostic.Severity.WARNING, Diagnostic.Severity.WARNING,
            Diagnostic.Severity.WARNING, Diagnostic.Severity.WARNING),
            result.reports().stream().map(item -> item.diagnostic().severity()).toList());
        assertEquals("2", result.macros().get("VALUE").tokens().getFirst().spelling());
    }
}
