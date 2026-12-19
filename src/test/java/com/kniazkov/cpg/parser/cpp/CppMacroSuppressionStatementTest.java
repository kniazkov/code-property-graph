/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.4/2", title = "Self-Reference During Rescanning", missing = {
    "Check suppression within a wholly generated function-like invocation."
})
class CppMacroSuppressionStatementTest {
    @Test
    void suppressedTokenDoesNotReviveButIndependentInvocationStillExpands() {
        final String source = """
            int F(int value);
            #define F(x) x
            #define SELF SELF
            #define A B
            #define B A
            int first() { return F(F)(2); }
            int later() { return F(3); }
            int g(int SELF, int A) { return SELF + A; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).toList();
            assertEquals(1, calls.size());
            assertEquals("F", ((NamedCall) calls.getFirst()).name());
            assertTrue(graph.edges(calls.getFirst()).stream().anyMatch(edge -> edge.relation() == Relation.CALLS));
            final var names = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast).toList();
            assertEquals(List.of("A", "SELF"), names.stream().map(Variable::name).sorted().toList());
            assertTrue(names.stream().allMatch(node -> graph.edges(node).stream().anyMatch(e -> e.relation() == Relation.REFERS_TO)));
            assertTrue(graph.treeNodes().stream().anyMatch(n -> n instanceof IntegerLiteral literal && literal.value() == 3));
        }
    }
}
