/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;

/**
 * Runs a group of independent passes against a common immutable input.
 */
public final class GraphPassGroup {

    private GraphPassGroup() {
    }

    /**
     * An independent pass with read access to the input and write access to shared results.
     */
    @FunctionalInterface
    public interface Pass {

        /**
         * Runs this pass. Use the writer on this thread and only during this call.
         *
         * @param input the unchanged input graph
         * @param writer the write-only destination for pass results
         * @throws Exception if the pass cannot finish
         */
        void run(Graph input, Writer writer) throws Exception;
    }

    /**
     * Adds analysis results, without access to the root or to snapshot creation.
     */
    public interface Writer {

        /**
         * Adds a semantic relation from source to target.
         *
         * @param source the relation source
         * @param target the relation target
         * @param relation the relation kind
         */
        void addEdge(Node source, Node target, Relation relation);

        /**
         * Adds a graph property, using the same conflict rules as {@link Graph.Builder}.
         *
         * @param node the property owner
         * @param key the property key
         * @param value the property value
         * @param <T> the property value type
         */
        <T> void addProperty(Node node, Property<T> key, T value);
    }

    /**
     * Runs the passes and returns a new graph only after every pass succeeds.
     *
     * <p>Passes must not depend on other passes in the same group. New detached
     * nodes are ordered by the supplied pass order and each pass's write order,
     * not by scheduling. The group copies graph data once into a builder and
     * once into the final snapshot; it does not copy the syntax nodes.</p>
     *
     * @param input the input snapshot
     * @param passes independent passes, in output ordering priority
     * @param executor the executor, which remains owned by the caller
     * @return the published graph, or the input if no passes were supplied
     * @throws InterruptedException if interrupted while waiting
     * @throws ExecutionException if a pass fails
     */
    public static Graph run(
        final Graph input, final List<? extends Pass> passes, final ExecutorService executor
    ) throws InterruptedException, ExecutionException {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(executor, "executor");
        final List<? extends Pass> group = List.copyOf(passes);
        if (group.isEmpty()) {
            return input;
        }

        final Graph.Builder result = input.edit();
        final List<Callable<List<Node>>> jobs = new ArrayList<>(group.size());
        for (final Pass pass : group) {
            jobs.add(() -> {
                final PassWriter writer = new PassWriter(result);
                try {
                    pass.run(input, writer);
                    if (writer.failure != null) {
                        throw writer.failure;
                    }
                    return writer.order;
                } finally {
                    writer.active = false;
                }
            });
        }

        final List<Node> order = new ArrayList<>(input.nodes());
        for (final var finished : executor.invokeAll(jobs)) {
            order.addAll(finished.get());
        }
        // Unsuccessful groups never reach create(); the private builder is discarded.
        return result.create(order);
    }

    private static final class PassWriter implements Writer {

        private final Graph.Builder result;
        private final Thread owner = Thread.currentThread();
        private final List<Node> order = new ArrayList<>();
        private final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        private boolean active = true;
        private RuntimeException failure;

        PassWriter(final Graph.Builder result) {
            this.result = result;
        }

        @Override
        public void addEdge(final Node source, final Node target, final Relation relation) {
            checkActive();
            try {
                result.addEdge(source, target, relation);
            } catch (final RuntimeException exception) {
                recordFailure(exception);
                throw exception;
            }
            remember(source);
            remember(target);
        }

        @Override
        public <T> void addProperty(final Node node, final Property<T> key, final T value) {
            checkActive();
            try {
                result.addProperty(node, key, value);
            } catch (final RuntimeException exception) {
                recordFailure(exception);
                throw exception;
            }
            remember(node);
        }

        private void checkActive() {
            if (Thread.currentThread() != owner || !active) {
                throw new IllegalStateException("Writer can only be used during its pass");
            }
        }

        private void recordFailure(final RuntimeException exception) {
            if (failure == null) {
                failure = exception;
            }
        }

        private void remember(final Node node) {
            if (seen.add(node)) {
                order.add(node);
            }
        }
    }
}
