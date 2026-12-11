/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Variable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(15)
class AnalysisOrchestratorTest {

    private static final Property<Integer> MARK_PROPERTY =
        new Property<>("orchestrator.mark", Integer.class);
    private static final Property<Integer> TOTAL_PROPERTY =
        new Property<>("orchestrator.total", Integer.class);

    @Test
    void independentPassesOverlapAndConsumerOnlySeesPublishedResults() throws Exception {
        final var root = new Variable(null, "root");
        final var input = Graph.builder().setRoot(root).create();
        final var synced = new CyclicBarrier(2);
        final var left = new Declarator(null, "left");
        final var right = new Declarator(null, "right");
        final var symbols = result(root, "symbols", Relation.DECLARES);
        final var names = result(root, "names", Relation.REFERS_TO);
        final var types = propertyResult(root, "types", TOTAL_PROPERTY);
        final var scan = contract("scan", List.of(), symbols, (graph, writer) -> {
            assertSame(input, graph);
            writer.addEdge(root, left, Relation.DECLARES);
            synced.await(5, TimeUnit.SECONDS);
            assertTrue(graph.edges(root).isEmpty());
        });
        final var lookup = contract("lookup", List.of(), names, (graph, writer) -> {
            assertSame(input, graph);
            writer.addEdge(root, right, Relation.REFERS_TO);
            synced.await(5, TimeUnit.SECONDS);
            assertTrue(graph.edges(root).isEmpty());
        });
        final var type = contract("type", List.of(symbols, names), types, (graph, writer) -> {
            assertEquals(Set.of(root), graph.incoming(left, Relation.DECLARES));
            assertEquals(Set.of(root), graph.incoming(right, Relation.REFERS_TO));
            writer.addProperty(root, TOTAL_PROPERTY, 2);
        });
        final var plan = PassPlan.build(List.of(scan, lookup, type), List.of(types));

        try (var workers = Executors.newFixedThreadPool(2)) {
            final var result = AnalysisOrchestrator.run(input, plan, workers);
            assertTrue(result.failures().isEmpty());
            assertEquals(AnalysisOrchestrator.Status.READY, result.status(types));
            assertEquals(Optional.of(2), result.graph().property(root, TOTAL_PROPERTY));
            assertTrue(input.edges(root).isEmpty());
            assertFalse(workers.isShutdown());
        }
    }

    @Test
    void emptyCallOutputIsReadyButUnselectedOutputIsNotRun() throws Exception {
        final var root = new Variable(null, "no calls");
        final var input = Graph.builder().setRoot(root).create();
        final var calls = result(root, "calls", Relation.CALLS);
        final var types = propertyResult(root, "types", TOTAL_PROPERTY);
        final var names = result(root, "names", Relation.REFERS_TO);
        final var produce = contract("calls", List.of(), calls, (graph, writer) -> {});
        final var consume = contract("type", List.of(calls), types, (graph, writer) -> {
            assertTrue(graph.edges(root).isEmpty());
            writer.addProperty(root, TOTAL_PROPERTY, 0);
        });
        final var unselected = contract("names", List.of(), names, (graph, writer) -> fail("not requested"));
        final var plan = PassPlan.build(List.of(produce, consume, unselected), List.of(types));

        try (var workers = Executors.newSingleThreadExecutor()) {
            final var result = AnalysisOrchestrator.run(input, plan, workers);
            assertTrue(result.failures().isEmpty());
            assertEquals(AnalysisOrchestrator.Status.READY, result.status(calls));
            assertEquals(AnalysisOrchestrator.Status.NOT_RUN, result.status(names));
            assertEquals(Optional.of(0), result.graph().property(root, TOTAL_PROPERTY));
            final var empty = AnalysisOrchestrator.run(input, PassPlan.build(List.of(produce), List.of()), workers);
            assertSame(input, empty.graph());
            assertEquals(AnalysisOrchestrator.Status.NOT_RUN, empty.status(calls));
        }
    }

    @Test
    void failedGroupDiscardsAllItsWritesAndSkipsConsumers() throws Exception {
        final var root = new Variable(null, "root");
        final var discardedNode = new Declarator(null, "discarded");
        final var failedNode = new Declarator(null, "failed");
        final var otherFailedNode = new Declarator(null, "also failed");
        final var input = Graph.builder().setRoot(root).create();
        final var names = propertyResult(root, "names", MARK_PROPERTY);
        final var calls = result(root, "calls", Relation.CALLS);
        final var declarations = result(root, "declarations", Relation.DECLARES);
        final var other = result(root, "other", Relation.CALLS);
        final var types = propertyResult(root, "types", TOTAL_PROPERTY);
        final var first = contract("first", List.of(), names, (graph, writer) ->
            writer.addProperty(root, MARK_PROPERTY, 5));
        final var broken = new IllegalArgumentException("broken producer");
        final var second = contract("second", List.of(names), calls, (graph, writer) -> {
            writer.addEdge(root, failedNode, Relation.CALLS);
            throw broken;
        });
        final var peer = contract("peer", List.of(names), declarations, (graph, writer) ->
            writer.addEdge(root, discardedNode, Relation.DECLARES));
        final var anotherError = new IllegalStateException("another broken producer");
        final var secondFailure = contract("other", List.of(names), other, (graph, writer) -> {
            writer.addEdge(root, otherFailedNode, Relation.CALLS);
            throw anotherError;
        });
        final var last = contract("last", List.of(calls, declarations, other), types,
            (graph, writer) -> fail("consumer must not start after a producer fails"));
        final var plan = PassPlan.build(List.of(first, second, peer, secondFailure, last), List.of(types));

        try (var workers = Executors.newFixedThreadPool(3)) {
            final var result = AnalysisOrchestrator.run(input, plan, workers);
            assertEquals(List.of(new AnalysisOrchestrator.Failure(second, broken),
                new AnalysisOrchestrator.Failure(secondFailure, anotherError)), result.failures());
            assertEquals(AnalysisOrchestrator.Status.READY, result.status(names));
            assertEquals(AnalysisOrchestrator.Status.FAILED, result.status(calls));
            assertEquals(AnalysisOrchestrator.Status.FAILED, result.status(other));
            assertEquals(AnalysisOrchestrator.Status.DISCARDED, result.status(declarations));
            assertEquals(AnalysisOrchestrator.Status.NOT_RUN, result.status(types));
            assertEquals(Optional.of(5), result.graph().property(root, MARK_PROPERTY));
            assertTrue(input.property(root, MARK_PROPERTY).isEmpty());
            assertTrue(result.graph().edges(root).isEmpty());
            assertEquals(Set.of(root), result.graph().nodes());
            final var retry = AnalysisOrchestrator.run(input,
                PassPlan.build(List.of(first), List.of(names)), workers);
            assertTrue(retry.failures().isEmpty());
            assertEquals(Optional.of(5), retry.graph().property(root, MARK_PROPERTY));
        }
    }

    @Test
    void oneWorkerAndReversedParallelOrderPublishTheSameGraph() throws Exception {
        final var root = new Variable(null, "root");
        final var left = new Declarator(null, "left");
        final var right = new Declarator(null, "right");
        final var input = Graph.builder().setRoot(root).create();

        try (var single = Executors.newSingleThreadExecutor();
             var parallel = Executors.newFixedThreadPool(2)) {
            final String sequential = serializedGraph(input, left, right, single, -1);
            assertEquals(sequential, serializedGraph(input, left, right, parallel, 0));
            assertEquals(sequential, serializedGraph(input, left, right, parallel, 1));
        }
    }

    private static String serializedGraph(
        final Graph input, final Node left, final Node right, final ExecutorService executor, final int first
    ) throws Exception {
        final Node root = input.root();
        final var names = result(root, "names", Relation.REFERS_TO);
        final var symbols = result(root, "symbols", Relation.DECLARES);
        final var types = propertyResult(root, "types", TOTAL_PROPERTY);
        final var wroteFirst = new CountDownLatch(1);
        final List<Integer> finishOrder = Collections.synchronizedList(new ArrayList<>());
        final var a = contract("left", List.of(), names, (graph, writer) -> {
            if (first == 1) {
                assertTrue(wroteFirst.await(5, TimeUnit.SECONDS));
            }
            writer.addEdge(root, left, Relation.REFERS_TO);
            finishOrder.add(0);
            if (first == 0) {
                wroteFirst.countDown();
            }
        });
        final var b = contract("right", List.of(), symbols, (graph, writer) -> {
            if (first == 0) {
                assertTrue(wroteFirst.await(5, TimeUnit.SECONDS));
            }
            writer.addEdge(root, right, Relation.DECLARES);
            finishOrder.add(1);
            if (first == 1) {
                wroteFirst.countDown();
            }
        });
        final var both = contract("both", List.of(names, symbols), types, (graph, writer) ->
            writer.addProperty(root, TOTAL_PROPERTY, graph.edges(root).size()));
        final var result = AnalysisOrchestrator.run(input,
            PassPlan.build(List.of(a, b, both), List.of(types)), executor);
        assertTrue(result.failures().isEmpty());
        assertEquals(Optional.of(2), result.graph().property(root, TOTAL_PROPERTY));
        assertEquals(first == 1 ? List.of(1, 0) : List.of(0, 1), finishOrder);
        return GraphSerializer.serialize(result.graph());
    }

    private static PassContract contract(
        final String name, final List<ScopedResult> requires, final ScopedResult provides, final Pass pass
    ) {
        return new PassContract(name, requires, List.of(provides), pass);
    }

    private static ScopedResult propertyResult(final Node scope, final String name, final Property<?> property) {
        return new ScopedResult(new AnalysisProduct(name, Set.of(), Set.of(property)), scope);
    }

    private static ScopedResult result(final Node scope, final String name, final Relation relation) {
        return new ScopedResult(new AnalysisProduct(name, Set.of(relation), Set.of()), scope);
    }
}
