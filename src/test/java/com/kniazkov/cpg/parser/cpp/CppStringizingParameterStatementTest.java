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
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.StringLiteral;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.2/1", title = "The # Operator Requires a Parameter")
class CppStringizingParameterStatementTest {
    @Test
    void badHashRetainsThePreviousDefinition() {
        final String source = """
            #define STR(x) %:x
            #define STR(x) #other
            int f() { log(STR(tile)); return 0; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var errors = DiagnosticCollector.collect(graph);
            assertEquals(1, errors.size());
            assertEquals(2, errors.getFirst().fragment().orElseThrow().begin().line());
            final var string = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                .map(StringLiteral.class::cast).findFirst().orElseThrow();
            assertEquals("tile", string.value());
            final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, string, Relation.HAS_MACRO_EXPANSION);
            final var definition = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_DEFINITION);
            assertTrue(CppMacroArgumentCountStatementTest.text(source, definition).endsWith("%:x"));
        }
    }
}
