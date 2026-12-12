/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Variable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.RepeatedTest;

class GraphConcurrentBuilderTest {

    private static final int WRITERS = 8;
    private static final int PER_WRITER = 500;
    private static final int TOTAL = WRITERS * PER_WRITER;
    private static final Property<Integer> BASE_PROPERTY =
        new Property<>("test.writers.base", Integer.class);
    private static final Property<Integer> WORKER_PROPERTY =
        new Property<>("test.writers.worker", Integer.class);

    @RepeatedTest(3)
    void concurrentEdgeWritesKeepEveryTargetAndDeduplicateExactEdges() throws Exception {
        final var root = new Variable(null, "root");
        final var base = new Declarator(null, "base");
        final var targets = IntStream.range(0, TOTAL)
            .mapToObj(index -> new Declarator(null, "target" + index)).toList();
        final List<Node> workers = workerNodes();
        final var original = Graph.builder().setRoot(root)
            .addEdge(root, base, Relation.REFERS_TO).create();
        final var builder = original.edit();
        final var shared = new Declarator(null, "shared");

        runWriters(worker -> {
            builder.addEdge(root, base, Relation.REFERS_TO);
            builder.addEdge(root, shared, Relation.REFERS_TO);
            for (int i = 0; i < PER_WRITER; i++) {
                builder.addEdge(root, targets.get(worker * PER_WRITER + i), Relation.REFERS_TO);
            }
            builder.addEdge(workers.get(worker), base, Relation.REFERS_TO);
        });

        final var snapshot = builder.create();
        final var edges = snapshot.edges(root);
        assertEquals(TOTAL + 2, edges.size());
        for (final Node target : targets) {
            assertTrue(edges.contains(new Edge(target, Relation.REFERS_TO)));
        }
        assertTrue(edges.contains(new Edge(base, Relation.REFERS_TO)));
        assertTrue(edges.contains(new Edge(shared, Relation.REFERS_TO)));
        assertEquals(WRITERS + 1, snapshot.incoming(base, Relation.REFERS_TO).size());
        for (final Node worker : workers) {
            assertEquals(Set.of(new Edge(base, Relation.REFERS_TO)), snapshot.edges(worker));
        }
        assertEquals(Set.of(new Edge(base, Relation.REFERS_TO)), original.edges(root));
        assertEquals(Set.of(root), original.incoming(base, Relation.REFERS_TO));
        assertThrows(UnsupportedOperationException.class, edges::clear);

        final var later = new Declarator(null, "later");
        builder.addEdge(root, later, Relation.REFERS_TO);
        assertTrue(snapshot.incoming(later, Relation.REFERS_TO).isEmpty());
        assertEquals(Set.of(root), builder.create().incoming(later, Relation.REFERS_TO));
    }

    @RepeatedTest(3)
    void concurrentPropertyWritesKeepEveryValueAndIsolateNodes() throws Exception {
        final var root = new Variable(null, "root");
        final List<Node> workers = workerNodes();
        final var keys = IntStream.range(0, TOTAL)
            .mapToObj(index -> new Property<>("test.writers.value." + index, Integer.class))
            .toList();
        final var original = Graph.builder().setRoot(root)
            .addProperty(root, BASE_PROPERTY, -1).create();
        final var builder = original.edit();

        runWriters(worker -> {
            builder.addProperty(root, BASE_PROPERTY, -1);
            for (int i = 0; i < PER_WRITER; i++) {
                final int index = worker * PER_WRITER + i;
                builder.addProperty(root, keys.get(index), index);
            }
            builder.addProperty(workers.get(worker), WORKER_PROPERTY, worker);
        });

        final var snapshot = builder.create();
        assertEquals(TOTAL + 2, snapshot.properties(root).size());
        assertEquals(Optional.of(-1), snapshot.property(root, BASE_PROPERTY));
        assertEquals(Optional.of("root"), snapshot.property(root, Properties.NAME_PROPERTY));
        for (int index = 0; index < TOTAL; index++) {
            assertEquals(Optional.of(index), snapshot.property(root, keys.get(index)));
        }
        for (int worker = 0; worker < WRITERS; worker++) {
            assertEquals(Optional.of(worker), snapshot.property(workers.get(worker), WORKER_PROPERTY));
        }
        assertEquals(2, original.properties(root).size());
        assertTrue(original.property(workers.getFirst(), WORKER_PROPERTY).isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.properties(root).clear());

        builder.addProperty(root, WORKER_PROPERTY, 99);
        assertTrue(snapshot.property(root, WORKER_PROPERTY).isEmpty());
        assertEquals(Optional.of(99), builder.create().property(root, WORKER_PROPERTY));
    }

    private static List<Node> workerNodes() {
        return IntStream.range(0, WRITERS).<Node>mapToObj(i -> new Variable(null, "worker")).toList();
    }

    private static void runWriters(final IntConsumer action) throws Exception {
        final var barrier = new CyclicBarrier(WRITERS);
        final var pool = Executors.newFixedThreadPool(WRITERS);
        try {
            final List<Future<Void>> results = new ArrayList<>(WRITERS);
            for (int i = 0; i < WRITERS; i++) {
                final int worker = i;
                results.add(pool.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    action.accept(worker);
                    return null;
                }));
            }
            for (final Future<Void> result : results) {
                result.get(15, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
