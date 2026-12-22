/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.InactiveCode;
import java.util.Comparator;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConditionalPresenceTest {
    @Test
    void selectedNestedOccurrenceAndCommonCallRemainDistinctAfterJson() throws Exception {
        final String text = """
            #include "config.h"
            void dma();
            void cpu();
            void run() {
            #ifdef USE_DMA
                dma();
            #else
            #if 1
                cpu();
            #endif
            #endif
                cpu();
            }
            """;
        try (var parser = parser(Map.of())) {
            final var graph = parser.parse(new StringSource("main.cpp", text));
            checkCalls(graph);
            checkCalls(GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
        }
        try (var parser = parser(Map.of("config.h", "#define USE_DMA 1"))) {
            final var graph = parser.parse(new StringSource("main.cpp", text));
            assertEquals(2, graph.treeNodes().stream().filter(NamedCall.class::isInstance).count());
            assertTrue(graph.treeNodes().stream().noneMatch(node -> contingent(graph, node)));
        }
    }

    private static void checkCalls(final Graph graph) {
        final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .sorted(Comparator.comparingInt(call -> call.fragment().orElseThrow().begin().line())).toList();
        assertEquals(2, calls.size());
        assertNotSame(calls.get(0), calls.get(1));
        assertEquals("cpu", calls.get(0).name());
        assertEquals("cpu", calls.get(1).name());
        assertTrue(contingent(graph, calls.get(0)));
        assertFalse(contingent(graph, calls.get(1)));
        final var cpu = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(node -> node.name().equals("cpu")).findFirst().orElseThrow();
        for (final var call : calls) {
            assertEquals(java.util.List.of(cpu), graph.edges(call).stream().filter(e -> e.relation() == Relation.CALLS)
                .map(e -> e.node()).toList());
        }
        assertTrue(graph.treeNodes().stream().filter(Function.class::isInstance).noneMatch(node -> contingent(graph, node)));
        assertTrue(graph.nodes().stream().anyMatch(InactiveCode.class::isInstance));
    }

    @Test
    void variantArgumentDoesNotMarkCommonCallOrFunction() {
        try (var parser = parser(Map.of())) {
            final var graph = parser.parse(new StringSource("main.cpp", """
                #include "missing.h"
                int use(int x);
                int common() { return use(
                #if CHOICE
                    10
                #else
                    20
                #endif
                ); }
                """));
            final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                .findFirst().orElseThrow();
            assertFalse(contingent(graph, call));
            final var argument = assertInstanceOf(IntegerLiteral.class, call.arguments().getFirst());
            assertEquals(20, argument.value());
            assertTrue(contingent(graph, argument));
            assertTrue(graph.treeNodes().stream().filter(Function.class::isInstance).noneMatch(node -> contingent(graph, node)));
        }
    }

    @Test
    void earlierUncertainBranchControlsConstantElifAndElse() {
        for (final String test : java.util.List.of("0", "1")) {
            try (var parser = parser(Map.of("tail.h", "int entered();"))) {
                final var graph = parser.parse(new StringSource("main.cpp", """
                    #include "missing.h"
                    #if FLAG
                    int unselected();
                    #elif %s
                    int via_elif() { return 1 + 2; }
                    #include "tail.h"
                    #else
                    int via_else() { return 3 + 4; }
                    #include "tail.h"
                    #endif
                    #include "tail.h"
                    """.formatted(test)));
                final var expected = test.equals("1") ? "via_elif" : "via_else";
                final var selected = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                    .filter(function -> function.name().equals(expected)).findFirst().orElseThrow();
                final var statement = assertInstanceOf(com.kniazkov.cpg.tree.Return.class, selected.body().statements().getFirst());
                assertTrue(contingent(graph, selected));
                assertTrue(contingent(graph, statement.expression().orElseThrow()));
                assertEquals(1, graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                    .filter(function -> function.name().equals("entered") && contingent(graph, function)).count());
                assertEquals(2, graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                    .filter(function -> function.name().equals("entered")).count());
                assertTrue(graph.nodes().stream().filter(InactiveCode.class::isInstance).noneMatch(node ->
                    contingent(graph, node) || graph.edges(node).stream().anyMatch(e -> e.relation() == Relation.CALLS)));
            }
        }
    }

    private static boolean contingent(final Graph graph, final Node node) {
        return graph.property(node, Properties.MAY_BE_ABSENT).orElse(false);
    }

    private static Parser parser(final Map<String, String> headers) {
        return new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(SourceProvider.inMemory(headers)).build());
    }
}
