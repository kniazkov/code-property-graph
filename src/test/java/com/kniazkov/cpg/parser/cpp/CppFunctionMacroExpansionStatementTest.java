/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/9", title = "Function-Like Macro Expansion")
class CppFunctionMacroExpansionStatementTest {
    @Test
    void ordinaryAliasFindsTheWrittenMultilineOpenerAndRetainsItsArgumentOrigin() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var source = new com.kniazkov.cpg.tree.StringSource("bridge.cpp", """
                #define PASS(x)  x
                #define BRIDGE PASS
                int value() { return BRIDGE
                    (16); }
                """);
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var literal = DirectiveLifecycleChecks.value(graph, "value");
            assertEquals(16, literal.value());
            final var bridge = DirectiveLifecycleChecks.assertBinding(graph, "value", "BRIDGE", 3, 2);
            final var pass = DirectiveLifecycleChecks.targets(graph, bridge, Relation.NESTED_MACRO_EXPANSION).getFirst();
            assertEquals("PASS", DirectiveLifecycleChecks.name(graph, pass));
            final var invocation = DirectiveLifecycleChecks.targets(graph, pass, Relation.HAS_MACRO_INVOCATION).getFirst();
            assertEquals(3, invocation.fragment().orElseThrow().begin().line());
            assertEquals(4, invocation.fragment().orElseThrow().end().line());
            final var emitted = DirectiveLifecycleChecks.targets(graph, pass, Relation.HAS_MACRO_TOKEN).getFirst();
            final var argument = DirectiveLifecycleChecks.targets(graph, emitted, Relation.MACRO_ARGUMENT_ORIGIN).getFirst();
            assertEquals("16", DirectiveLifecycleChecks.name(graph, argument));
            assertEquals(4, argument.fragment().orElseThrow().begin().line());
        }
    }

    @Test
    void repeatedArgumentCreatesDistinctCallsWithOneWrittenOriginAfterJson() throws Exception {
        final String source = "#define SQUARE(x) ((x) * (x))\n"
            + "int get() { return 3; }\nint f() { return SQUARE(get()); }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                assertTrue(graph.treeNodes().stream().anyMatch(Multiplication.class::isInstance));
                final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).toList();
                assertEquals(2, calls.size());
                assertNotSame(calls.getFirst(), calls.getLast());
                final var target = ((TranslationUnit) graph.root()).functions().getFirst();
                final var invocation = CppMacroArgumentCountStatementTest.calls(graph).getFirst();
                final var argument = only(graph, invocation, Relation.HAS_MACRO_ARGUMENT);
                assertEquals("get()", CppMacroArgumentCountStatementTest.text(source, argument));
                assertEquals(source.lastIndexOf("get()"), argument.fragment().orElseThrow().begin().offset());
                for (final var call : calls) {
                    assertSame(target, only(graph, call, Relation.CALLS));
                    assertSame(argument, only(graph, call, Relation.MACRO_ARGUMENT_ORIGIN));
                    final var expansion = only(graph, call, Relation.HAS_MACRO_EXPANSION);
                    assertSame(invocation, only(graph, expansion, Relation.HAS_MACRO_INVOCATION));
                    assertSame(only(graph, invocation, Relation.HAS_MACRO_DEFINITION),
                        only(graph, expansion, Relation.HAS_MACRO_DEFINITION));
                }
            }
        }
    }

    static Node only(final Graph graph, final Node from, final Relation relation) {
        final var targets = graph.edges(from).stream().filter(edge -> edge.relation() == relation)
            .map(edge -> edge.node()).toList();
        assertEquals(1, targets.size(), relation.toString());
        return targets.getFirst();
    }
}
