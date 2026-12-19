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
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.3/1", title = "Placement of ##")
class CppPastePlacementStatementTest {
    @Test
    void rejectsBothEdgesAndKeepsEarlierDefinitions() {
        final String source = """
            #define HEAD 7
            #define HEAD ## 3
            #define TAIL(x) x
            #define TAIL(x) x %:%:
            #define CAT(a,b) a ## b
            int f() { return TAIL(HEAD) + CAT(1,2); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var issues = DiagnosticCollector.collect(graph);
            assertEquals(List.of(2, 4), issues.stream().map(d -> d.fragment().orElseThrow().begin().line()).toList());
            assertTrue(issues.stream().allMatch(d -> d.code().equals("preprocessing.invalidMacroDirective")));
            assertEquals(List.of(7, 12), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
        }
    }
}
