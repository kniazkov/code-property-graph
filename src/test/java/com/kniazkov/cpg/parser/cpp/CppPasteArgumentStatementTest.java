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

@Statement(corpus = "cpp/03", id = "16.3.3/2", title = "Parameters Next to ##", missing = {
    "Check the same raw substitution in a generated invocation."
})
class CppPasteArgumentStatementTest {
    @Test
    void directPasteUsesWrittenTokenAndOrdinaryBoundaryTokensRemain() {
        final String source = """
            #define N 16
            #define CAT(a,b) a ## b
            #define vN 7
            int f() { return CAT(v,N) + CAT(1 + 2,3) + CAT(,8) + CAT(9,) + CAT(,) 5; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            assertEquals(List.of(1, 5, 7, 8, 9, 23), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
        }
    }
}
