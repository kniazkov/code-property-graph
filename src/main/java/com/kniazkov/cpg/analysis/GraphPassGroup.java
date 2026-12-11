/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
        return runGroup(input, passes, executor);
    }

    static Graph runGroup(
        final Graph input, final List<? extends Pass> passes, final ExecutorService executor
    ) throws InterruptedException, GroupFailure {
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
        final Map<Integer, Throwable> failures = new LinkedHashMap<>();
        final var finished = executor.invokeAll(jobs);
        // Inspect every outcome before discarding a failed group, in declared pass order.
        for (int index = 0; index < finished.size(); index++) {
            try {
                order.addAll(finished.get(index).get());
            } catch (final ExecutionException failure) {
                failures.put(index, failure.getCause());
            }
        }
        if (!failures.isEmpty()) {
            throw new GroupFailure(failures);
        }
        return result.create(order);
    }

    /** Keeps pass positions available to the orchestrator without changing the public exception type. */
    static final class GroupFailure extends ExecutionException {

        private static final long serialVersionUID = 1L;

        private final Map<Integer, Throwable> causes;

        private GroupFailure(final Map<Integer, Throwable> causes) {
            super(causes.values().iterator().next());
            this.causes = Map.copyOf(causes);
        }

        Map<Integer, Throwable> causes() {
            return causes;
        }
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
