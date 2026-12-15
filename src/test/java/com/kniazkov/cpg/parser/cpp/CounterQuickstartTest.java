/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Executable companion to the Counter quickstart. */
class CounterQuickstartTest {

    @Test
    void parseAndQueryCounter() throws Exception {
        final String path = "/fixtures/cpp/03/Counter.cpp";
        final StringSource source;
        try (var stream = CounterQuickstartTest.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing example: " + path);
            }
            source = new StringSource("Counter.cpp", new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }

        final Graph graph;
        try (var parser = new Parser(Language.CPP03)) {
            graph = parser.parse(source);
        }
        final var main = ((TranslationUnit) graph.root()).functions().getFirst();
        final var statements = main.body().statements();
        final var loop = (For) statements.get(1);
        final var addCall = (MemberCall) ((ExpressionStatement) loop.body()).expression().orElseThrow();
        final var getCall = (MemberCall) ((Return) statements.getLast()).expression().orElseThrow();
        final var counter = ((Declaration) loop.initializer().orElseThrow()).declarators().getFirst();

        final var candidates = targets(graph, addCall, Relation.CALLS);
        assertEquals(1, candidates.size());
        final var add = (Function) candidates.getFirst();
        assertEquals("add", add.name());
        final var branch = (If) add.body().statements().getFirst();
        final var thenEntry = targets(graph, branch.condition(), Relation.CFG_TRUE).getFirst();
        final var normalExit = targets(graph, branch.condition(), Relation.CFG_FALSE).getFirst();
        assertFalse(thenEntry == normalExit);
        assertSame(targets(graph, add, Relation.HAS_EXIT).getFirst(), normalExit);

        final var sources = dataSources(graph, getCall);
        assertTrue(sources.contains(counter));
        assertTrue(sources.contains(addCall.arguments().getFirst()));
        final int firstValue = graph.property(counter.initializer().orElseThrow(), Properties.CONSTANT_VALUE)
            .orElseThrow();
        assertEquals(-1, firstValue);
        assertFalse(GraphSerializer.serialize(graph).isBlank());

        final var selective = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALLS).build();
        final var syntaxOnly = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        try (var calls = new Parser(selective); var syntax = new Parser(syntaxOnly)) {
            final var callGraph = calls.parse(source);
            assertTrue(hasRelation(callGraph, Relation.CALLS));
            assertFalse(hasRelation(callGraph, Relation.CFG_NEXT));
            assertFalse(hasRelation(callGraph, Relation.DFG_RETURN));
            final var tree = syntax.parse(source);
            assertTrue(tree.nodes().stream().allMatch(node -> tree.edges(node).isEmpty()));
        }
        System.out.printf("CALLS: %s; if has distinct outcomes: %s; i is a source of get(): %s; i starts at %d%n",
            add.name(), thenEntry != normalExit, sources.contains(counter), firstValue);
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }

    private static boolean hasRelation(final Graph graph, final Relation relation) {
        return graph.nodes().stream().anyMatch(node -> !targets(graph, node, relation).isEmpty());
    }

    private static Set<Node> dataSources(final Graph graph, final Node consumer) {
        final var seen = new HashSet<Node>();
        final var sources = new LinkedHashSet<Node>();
        final var pending = new ArrayDeque<Node>();
        pending.push(consumer);
        // Follow value dependencies backwards, never CALLS, CFG, REFERS_TO or FLOW_* provenance.
        while (!pending.isEmpty()) {
            final Node current = pending.pop();
            if (seen.add(current)) {
                for (final var relation : Relation.values()) {
                    if (relation.isDataFlow()) {
                        final var inputs = graph.incoming(current, relation);
                        sources.addAll(inputs);
                        pending.addAll(inputs);
                    }
                }
            }
        }
        return sources;
    }
}
