/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.GraphPassGroup;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.dataflow.DataFlowPass.Endpoint;
import com.kniazkov.cpg.analysis.dataflow.DataFlowPass.Fact;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.DataFlowOccurrence;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class DataFlowPassTest {

    @Test
    void preparedReceiverFactsKeepTwoInstancesIsolatedInBothOrdersAndAfterJson() throws Exception {
        final String text = """
            class Counter {
                int value;
            public:
                Counter() : value(0) {}
                void add(int n) { if (n > 0) value += n; }
                int get() const { return value; }
            };
            int f(int i) { Counter a, b; a.add(i); b.get(); return a.get(); }
            """;
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.CFG, AnalysisResult.CALLS).build()); var workers = Executors.newSingleThreadExecutor()) {
            final var input = parser.parse(text);
            final var unit = (TranslationUnit) input.root();
            final var clazz = unit.classes().getFirst();
            final var methods = clazz.members().stream().filter(Function.class::isInstance)
                .map(Function.class::cast).toList();
            final var parameter = methods.getFirst().parameters().getFirst();
            final var returned = (Return) methods.getLast().body().statements().getFirst();
            final var initializer = clazz.members().stream().filter(Constructor.class::isInstance)
                .map(Constructor.class::cast).findFirst().orElseThrow().initializers().getFirst();
            final var field = ((Declaration) clazz.members().getFirst()).declarators().getFirst();
            final var caller = unit.functions().getFirst();
            final Sites sites = Sites.of(input);
            final var effects = ReceiverCallFlow.analyze(input, caller);
            assertEquals(Set.of(initializer, sites.add()), effects.get(sites.aGet()).returnSources());
            assertEquals(Set.of(initializer), effects.get(sites.bGet()).returnSources());
            assertTrue(effects.get(sites.add()).writeSources().get(new StorageLocation.Field(sites.a(), field))
                .contains(caller.parameters().getFirst()));

            final var initA = new Endpoint(initializer, null, sites.a());
            final var initB = new Endpoint(initializer, null, sites.b());
            final var formal = new Endpoint(parameter, sites.add(), sites.a());
            final var write = new Endpoint(field, sites.add(), sites.a());
            final var readA = new Endpoint(returned.expression().orElseThrow(), sites.aGet(), sites.a());
            final var readB = new Endpoint(returned.expression().orElseThrow(), sites.bGet(), sites.b());
            final var retA = new Endpoint(returned, sites.aGet(), sites.a());
            final var retB = new Endpoint(returned, sites.bGet(), sites.b());
            final var facts = List.of(
                new Fact(Endpoint.syntax(sites.a()), initA, Relation.DFG_INITIALIZES),
                new Fact(Endpoint.syntax(sites.b()), initB, Relation.DFG_INITIALIZES),
                new Fact(Endpoint.syntax(sites.add().arguments().getFirst()), formal, Relation.DFG_ARGUMENT),
                new Fact(formal, write, Relation.DFG_WRITE),
                new Fact(initA, readA, Relation.DFG_READ),
                new Fact(write, readA, Relation.DFG_READ),
                new Fact(initB, readB, Relation.DFG_READ),
                new Fact(readA, retA, Relation.DFG_RETURN),
                new Fact(readB, retB, Relation.DFG_RETURN),
                new Fact(retA, Endpoint.syntax(sites.aGet()), Relation.DFG_RETURN),
                new Fact(retB, Endpoint.syntax(sites.bGet()), Relation.DFG_RETURN)
            );
            assertFalse(reaches(input, sites.add().arguments().getFirst(), sites.aGet()));
            assertFalse(reaches(input, sites.b(), sites.bGet()));
            for (final var order : List.of(facts, facts.reversed())) {
                final var graph = GraphPassGroup.run(input, List.of(new DataFlowPass(order)), workers);
                assertEquals(input.treeNodes(), graph.treeNodes());
                assertPaths(graph);
                assertPaths(GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
            }
        }
    }

    private static void assertPaths(final Graph graph) {
        final var sites = Sites.of(graph);
        assertTrue(reaches(graph, sites.add().arguments().getFirst(), sites.aGet()));
        assertFalse(reaches(graph, sites.add().arguments().getFirst(), sites.bGet()));
        assertTrue(reaches(graph, sites.b(), sites.bGet()));
        assertFalse(reaches(graph, sites.b(), sites.aGet()));
        final var bReturn = DataFlowPass.sources(graph, sites.bGet()).iterator().next();
        assertTrue(bReturn instanceof DataFlowOccurrence);
        assertEquals(1, DataFlowPass.sources(graph, sites.bGet()).size());
        assertEquals(Set.of(sites.b()), targets(graph, bReturn, Relation.FLOW_RECEIVER));
        assertEquals(Set.of(sites.bGet()), targets(graph, bReturn, Relation.FLOW_CALL));
        final var aReturn = DataFlowPass.sources(graph, sites.aGet()).iterator().next();
        assertFalse(aReturn == bReturn);
        assertEquals(targets(graph, aReturn, Relation.FLOW_ORIGIN), targets(graph, bReturn, Relation.FLOW_ORIGIN));
        assertEquals(8, graph.nodes().stream().filter(DataFlowOccurrence.class::isInstance).count());
    }

    private static Set<Node> targets(final Graph graph, final Node node, final Relation relation) {
        final var targets = new HashSet<Node>();
        graph.edges(node).stream().filter(edge -> edge.relation() == relation).forEach(edge -> targets.add(edge.node()));
        return targets;
    }

    private static boolean reaches(final Graph graph, final Node from, final Node to) {
        final var pending = new ArrayDeque<Node>();
        final var seen = new HashSet<Node>();
        pending.add(from);
        while (!pending.isEmpty()) {
            final var current = pending.remove();
            if (current == to) {
                return true;
            }
            if (seen.add(current)) {
                graph.edges(current).stream().filter(edge -> edge.relation().isDataFlow())
                    .forEach(edge -> pending.add(edge.node()));
            }
        }
        return false;
    }

    private record Sites(com.kniazkov.cpg.tree.Declarator a, com.kniazkov.cpg.tree.Declarator b,
                         MemberCall add, MemberCall aGet, MemberCall bGet) {
        private static Sites of(final Graph graph) {
            final var unit = (TranslationUnit) graph.root();
            final var stmts = unit.functions().getFirst().body().statements();
            final var declared = ((Declaration) stmts.getFirst()).declarators();
            return new Sites(declared.getFirst(), declared.getLast(),
                (MemberCall) ((ExpressionStatement) stmts.get(1)).expression().orElseThrow(),
                (MemberCall) ((Return) stmts.getLast()).expression().orElseThrow(),
                (MemberCall) ((ExpressionStatement) stmts.get(2)).expression().orElseThrow());
        }
    }
}
