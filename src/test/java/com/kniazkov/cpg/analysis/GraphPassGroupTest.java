/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Edge;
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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class GraphPassGroupTest {

    private static final Property<Integer> MARK_PROPERTY =
        new Property<>("test.group.mark", Integer.class);
    private static final Property<Integer> EXTRA_PROPERTY =
        new Property<>("test.group.extra", Integer.class);

    @Test
    void publishesOnlyAfterAllWritersFinishAndKeepsInputUnchanged() throws Exception {
        final var root = new Variable(null, "root");
        final var input = Graph.builder().setRoot(root).create();
        final var target = new Declarator(null, "x");
        final var wrote = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var savedWriter = new AtomicReference<Writer>();
        final List<Pass> jobs = List.of(
            (graph, writer) -> {
                assertSame(input, graph);
                writer.addEdge(root, target, Relation.REFERS_TO);
                savedWriter.set(writer);
                wrote.countDown();
            },
            (graph, writer) -> {
                await(wrote);
                assertTrue(graph.edges(root).isEmpty());
                assertTrue(graph.property(target, MARK_PROPERTY).isEmpty());
                await(release);
                writer.addProperty(target, MARK_PROPERTY, 1);
            }
        );

        try (var caller = Executors.newSingleThreadExecutor();
             var workers = Executors.newFixedThreadPool(2)) {
            final var publication = caller.submit(() -> GraphPassGroup.run(input, jobs, workers));
            try {
                await(wrote);
                assertFalse(publication.isDone());
                assertFalse(input.nodes().contains(target));
                assertThrows(IllegalStateException.class,
                    () -> savedWriter.get().addProperty(root, EXTRA_PROPERTY, 9));
            } finally {
                release.countDown();
            }

            final Graph result = publication.get(10, TimeUnit.SECONDS);
            assertSame(root, result.root());
            assertEquals(Set.of(root), result.incoming(target, Relation.REFERS_TO));
            assertEquals(Optional.of(1), result.property(target, MARK_PROPERTY));
            assertTrue(input.edges(root).isEmpty());
            assertTrue(input.property(target, MARK_PROPERTY).isEmpty());
        }
    }

    @Test
    void failedOrConflictingGroupDoesNotPublishAndCanBeRetried() throws Exception {
        final var root = new Variable(null, "root");
        final var target = new Declarator(null, "x");
        final var input = Graph.builder().setRoot(root).create();
        final Pass edge = (graph, writer) -> {
            writer.addEdge(root, target, Relation.REFERS_TO);
            writer.addProperty(root, MARK_PROPERTY, 1);
        };
        try (var workers = Executors.newFixedThreadPool(2)) {
            final var broken = new IllegalArgumentException("pass failed");
            final var failure = assertThrows(ExecutionException.class, () -> GraphPassGroup.run(
                input, List.of(edge, (graph, writer) -> { throw broken; }), workers
            ));
            assertSame(broken, failure.getCause());
            final var conflict = assertThrows(ExecutionException.class, () -> GraphPassGroup.run(
                input, List.of(edge, (graph, writer) -> writer.addProperty(root, MARK_PROPERTY, 2)),
                workers
            ));
            assertInstanceOf(IllegalStateException.class, conflict.getCause());
            assertTrue(input.edges(root).isEmpty());
            assertTrue(input.property(root, MARK_PROPERTY).isEmpty());

            final Graph retry = GraphPassGroup.run(input, List.of(edge), workers);
            assertEquals(Set.of(root), retry.incoming(target, Relation.REFERS_TO));
            assertEquals(Optional.of(1), retry.property(root, MARK_PROPERTY));
        }
    }

    @Test
    void aCaughtWriteConflictStillPreventsPublication() throws Exception {
        final var root = new Variable(null, "root");
        final var input = Graph.builder().setRoot(root)
            .addProperty(root, MARK_PROPERTY, 1).create();
        final Pass catching = (graph, writer) -> {
            writer.addProperty(root, EXTRA_PROPERTY, 7);
            assertThrows(IllegalStateException.class,
                () -> writer.addProperty(root, MARK_PROPERTY, 2));
        };
        try (var worker = Executors.newSingleThreadExecutor()) {
            assertThrows(ExecutionException.class,
                () -> GraphPassGroup.run(input, List.of(catching), worker));
        }
        assertEquals(Optional.of(1), input.property(root, MARK_PROPERTY));
        assertTrue(input.property(root, EXTRA_PROPERTY).isEmpty());
    }

    @Test
    void reversedPassFinishOrderKeepsEdgesPropertiesAndJsonExactlyEqual() throws Exception {
        final var root = new Variable(null, "root");
        final var input = Graph.builder().setRoot(root).create();

        final var first = runWithFinishOrder(input, 0);
        final var second = runWithFinishOrder(input, 1);

        assertEquals(Set.of(0, 1), marksOnTargets(first));
        assertEquals(marksOnTargets(first), marksOnTargets(second));
        assertEquals(Optional.of(10), first.property(root, EXTRA_PROPERTY));
        assertEquals(first.properties(root), second.properties(root));
        assertEquals(GraphSerializer.serialize(first), GraphSerializer.serialize(second));
    }

    @Test
    void noPassReturnsTheOriginalSnapshot() throws Exception {
        final var input = Graph.builder().setRoot(new Variable(null, "root")).create();
        try (var worker = Executors.newSingleThreadExecutor()) {
            assertSame(input, GraphPassGroup.run(input, List.of(), worker));
        }
    }

    private static Set<Integer> marksOnTargets(final Graph graph) {
        final List<Integer> marks = new ArrayList<>();
        for (final Edge edge : graph.edges(graph.root())) {
            assertEquals(Relation.REFERS_TO, edge.relation());
            marks.add(graph.property(edge.node(), MARK_PROPERTY).orElseThrow());
            assertTrue(graph.parent(edge.node()).isEmpty());
        }
        return Set.copyOf(marks);
    }

    private static Graph runWithFinishOrder(final Graph input, final int first)
        throws Exception {
        final var ready = new CountDownLatch(2);
        final var firstDone = new CountDownLatch(1);
        final List<Integer> finishOrder = Collections.synchronizedList(new ArrayList<>());
        final List<Pass> jobs = List.of(
            orderedPass(0, first, ready, firstDone, finishOrder),
            orderedPass(1, first, ready, firstDone, finishOrder)
        );
        try (var workers = Executors.newFixedThreadPool(2)) {
            final Graph graph = GraphPassGroup.run(input, jobs, workers);
            assertEquals(List.of(first, 1 - first), finishOrder);
            return graph;
        }
    }

    private static Pass orderedPass(
        final int index, final int first, final CountDownLatch ready,
        final CountDownLatch firstDone, final List<Integer> finishOrder
    ) {
        return (input, writer) -> {
            final Node detached = new Declarator(null, "x");
            ready.countDown();
            await(ready);
            if (index != first) {
                await(firstDone);
            }
            writer.addEdge(input.root(), detached, Relation.REFERS_TO);
            writer.addProperty(detached, MARK_PROPERTY, index);
            writer.addProperty(input.root(), EXTRA_PROPERTY, 10);
            finishOrder.add(index);
            if (index == first) {
                firstDone.countDown();
            }
        };
    }

    private static void await(final CountDownLatch latch) throws InterruptedException {
        assertTrue(latch.await(10, TimeUnit.SECONDS), "pass did not reach the barrier");
    }
}
