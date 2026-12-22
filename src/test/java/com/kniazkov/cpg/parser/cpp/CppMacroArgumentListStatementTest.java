/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.cpp.MacroInvocation;
import com.kniazkov.cpg.tree.cpp.MacroOrigin;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/10", title = "Building the Argument List")
class CppMacroArgumentListStatementTest {
    @Test
    void selectsFirstArgumentAndAllowsANonemptyArgumentToExpandToNothing() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse("""
                #define FIRST(a, b) (a)
                #define KEEP(a, b) a b
                #define EMPTY
                int selected() { return FIRST(1, 2); }
                int erased() { return KEEP(8, EMPTY); }
                """));
            assertEquals(List.of(), com.kniazkov.cpg.analysis.DiagnosticCollector.collect(graph));
            assertEquals(1, DirectiveLifecycleChecks.value(graph, "selected").value());
            assertEquals(8, DirectiveLifecycleChecks.value(graph, "erased").value());
            final var call = CppMacroArgumentCountStatementTest.calls(graph).stream()
                .filter(n -> n.name().equals("KEEP")).findFirst().orElseThrow();
            assertEquals(2, call.actual());
            assertEquals("collected", call.status());
            final var raw = DirectiveLifecycleChecks.targets(graph, call, Relation.HAS_MACRO_ARGUMENT);
            assertEquals(List.of("8", "EMPTY"), raw.stream()
                .sorted(Comparator.comparingInt(n -> graph.property(n, MacroOrigin.TOKEN_INDEX).orElseThrow()))
                .map(n -> DirectiveLifecycleChecks.name(graph, n)).toList());
        }
    }

    @Test
    void collectsRawTokensAcrossLinesWithoutTreatingLiteralOrNestedCommasAsSeparators() {
        final String text = "#define ONE(x,y) 1\n#define NIL() 3\n#define EMPTY\n"
            + "int f() { return ONE\n((2, 3), \"a,b\"); }\n"
            + "int g() { return ONE(2;\n, 4); }\n"
            + "int z() { return NIL(); }\nint e() { return ONE(, EMPTY); }\n";
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(text);
            final var calls = CppMacroArgumentCountStatementTest.calls(graph);
            assertEquals(List.of(2, 2, 0, 2), calls.stream().map(MacroInvocation::actual).toList());
            assertEquals(List.of("collected", "collected", "collected", "emptyMacroArgument"),
                calls.stream().map(MacroInvocation::status).toList());
            final var first = graph.edges(calls.getFirst()).stream()
                .filter(edge -> edge.relation() == Relation.HAS_MACRO_ARGUMENT).map(edge -> edge.node())
                .sorted(Comparator.comparingInt(node -> graph.property(node, MacroOrigin.TOKEN_INDEX).orElseThrow()))
                .map(node -> CppMacroArgumentCountStatementTest.text(text, node)).toList();
            assertEquals(List.of("(2, 3)", "\"a,b\""), first);
            final var closing = graph.edges(calls.getFirst()).stream()
                .filter(edge -> edge.relation() == Relation.HAS_MACRO_CLOSING).findFirst().orElseThrow().node();
            assertEquals(")", CppMacroArgumentCountStatementTest.text(text, closing));
        }
    }
}
