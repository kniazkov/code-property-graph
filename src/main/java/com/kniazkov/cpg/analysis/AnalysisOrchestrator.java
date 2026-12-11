/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;

/**
 * Runs a validated plan in parallel groups with a stable graph snapshot between groups.
 */
final class AnalysisOrchestrator {

    private AnalysisOrchestrator() {
    }

    /**
     * Runs on the coordinating thread; only passes are submitted to the supplied executor.
     * Callers must not use one of that executor's workers to wait for this method. The executor
     * stays open and can be shared by multiple calls.
     *
     * <p>On pass failure, returns the last published snapshot and does not run later groups.
     * Writes from the failed group are discarded, including writes from its successful peers.</p>
     *
     * @throws InterruptedException if the coordinating thread is interrupted
     */
    static RunResult run(final Graph input, final PassPlan plan, final ExecutorService executor)
        throws InterruptedException {
        Graph graph = Objects.requireNonNull(input, "input");
        Objects.requireNonNull(executor, "executor");
        final Map<ScopedResult, Status> results = new HashMap<>();
        final List<Failure> failures = new ArrayList<>();
        for (final List<PassContract> group : groups(plan)) {
            try {
                graph = GraphPassGroup.runGroup(graph, group.stream().map(PassContract::pass).toList(), executor);
            } catch (final GraphPassGroup.GroupFailure failure) {
                for (int index = 0; index < group.size(); index++) {
                    final PassContract contract = group.get(index);
                    final Throwable cause = failure.causes().get(index);
                    if (cause != null) {
                        failures.add(new Failure(contract, cause));
                    }
                    mark(results, contract, cause == null ? Status.DISCARDED : Status.FAILED);
                }
                break;
            }
            // Publication, rather than a write to the graph, makes every declared result ready.
            for (final PassContract contract : group) {
                mark(results, contract, Status.READY);
            }
        }
        return new RunResult(graph, results, failures);
    }

    private static List<List<PassContract>> groups(final PassPlan plan) {
        final Map<PassContract, Integer> layers = new IdentityHashMap<>();
        final List<List<PassContract>> groups = new ArrayList<>();
        for (final PassPlan.Step step : plan.steps()) {
            int layer = 0;
            // The plan is in topological order, so each prerequisite already has a layer.
            // Neither worker completion order nor the pool size can change publication order.
            for (final PassContract prerequisite : step.prerequisites()) {
                layer = Math.max(layer, layers.get(prerequisite) + 1);
            }
            layers.put(step.contract(), layer);
            if (layer == groups.size()) {
                groups.add(new ArrayList<>());
            }
            groups.get(layer).add(step.contract());
        }
        return groups;
    }

    private static void mark(
        final Map<ScopedResult, Status> results, final PassContract contract, final Status status
    ) {
        for (final ScopedResult result : contract.provides()) {
            results.put(result, status);
        }
    }

    enum Status {
        NOT_RUN, READY, FAILED, DISCARDED
    }

    record Failure(PassContract contract, Throwable cause) {
    }

    /** The last published graph, plus readiness independent of its stored edges or properties. */
    record RunResult(Graph graph, Map<ScopedResult, Status> results, List<Failure> failures) {

        RunResult {
            results = Map.copyOf(results);
            failures = List.copyOf(failures);
        }

        Status status(final ScopedResult result) {
            return results.getOrDefault(result, Status.NOT_RUN);
        }
    }
}
