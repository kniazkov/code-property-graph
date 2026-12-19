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

@Statement(corpus = "cpp/03", id = "16.3.3/2", title = "Parameters Next to ##")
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
    @Test
    void generatedPasteGetsOuterPrescanButDirectPasteUsesRawTokens() {
        final String source = """
            #define N 16
            #define CAT(a,b) a ## b
            #define XCAT(a,b) CAT(a,b)
            int f(int vN, int v16) { return CAT(v,N) + XCAT(v,N) + XCAT(1,N); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            final var names = graph.treeNodes().stream().filter(com.kniazkov.cpg.tree.Variable.class::isInstance)
                .map(com.kniazkov.cpg.tree.Variable.class::cast).toList();
            assertEquals(List.of("v16", "vN"), names.stream().map(com.kniazkov.cpg.tree.Variable::name).sorted().toList());
            assertTrue(names.stream().allMatch(node -> graph.edges(node).stream().anyMatch(e -> e.relation() == Relation.REFERS_TO)));
            assertEquals(List.of(116), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
        }
    }
}
