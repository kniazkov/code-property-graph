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
import com.kniazkov.cpg.tree.PendingMacroExpression;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.1/1", title = "Argument Substitution", missing = {
    "Check nested function-like prescan and combined rescanning.",
    "Check parameters excluded from ordinary substitution by # or ##."
})
class CppMacroSubstitutionStatementTest {
    @Test
    void prescansUsedArgumentsAndKeepsAdjacentInvocationsIndependent() {
        final String source = """
            #define N 4
            #define COMBINE(x,y,unused) ((x) * (y))
            int ignored() { return 2; }
            int f(int COMBINE) {
                return COMBINE(N + 1, 7, ignored()) + COMBINE(8, N, ignored()) + COMBINE;
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            final var literals = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast)
                .filter(node -> graph.edges(node).stream().anyMatch(edge -> edge.relation() == Relation.MACRO_ARGUMENT_ORIGIN))
                .toList();
            assertEquals(List.of(1, 4, 4, 7, 8), literals.stream().map(IntegerLiteral::value).sorted().toList());
            final var origins = literals.stream().map(node ->
                CppFunctionMacroExpansionStatementTest.only(graph, node, Relation.MACRO_ARGUMENT_ORIGIN)
                    .fragment().orElseThrow()).toList();
            final int first = source.indexOf("N + 1");
            final int second = source.indexOf("8, N") + 3;
            assertEquals(List.of(first, first, first + 7, second - 3, second),
                origins.stream().map(range -> range.begin().offset()).sorted().toList());
            assertEquals(2, CppMacroArgumentCountStatementTest.calls(graph).size());
            assertTrue(graph.treeNodes().stream().noneMatch(NamedCall.class::isInstance));
            assertTrue(graph.treeNodes().stream().anyMatch(node -> node instanceof Variable variable
                && variable.name().equals("COMBINE")));
        }
    }
    @Test
    void leavesDeferredNestedExpansionPendingInsteadOfInventingAResolvedCall() {
        final String source = """
            int INNER(int value);
            #define INNER(x) (x)
            #define OUTER(x) (x)
            int f() { return OUTER(INNER(4)); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertTrue(graph.treeNodes().stream().anyMatch(PendingMacroExpression.class::isInstance));
            assertTrue(graph.treeNodes().stream().noneMatch(NamedCall.class::isInstance));
        }
    }
}
