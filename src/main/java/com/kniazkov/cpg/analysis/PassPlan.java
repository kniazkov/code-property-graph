/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Resolves requested results to an immutable topological plan, without executing any pass
 * or inspecting the graph for a readiness marker.
 */
record PassPlan(List<Step> steps) {

    PassPlan {
        steps = List.copyOf(steps);
    }

    /**
     * Finds the transitive prerequisites of each requested result. Every selected producer
     * appears once before all its consumers. Request order and requirement declaration order
     * break ties. Unrequested dependency chains do not need to be complete.
     *
     * @throws IllegalArgumentException for an ambiguous producer or an unsatisfiable request
     */
    static PassPlan build(final List<PassContract> contracts, final List<ScopedResult> requested) {
        final Map<ScopedResult, PassContract> producers = new HashMap<>();
        for (final PassContract contract : List.copyOf(contracts)) {
            for (final ScopedResult result : contract.provides()) {
                final PassContract previous = producers.putIfAbsent(result, contract);
                if (previous != null && previous != contract) {
                    throw new IllegalArgumentException("Multiple producers for " + result + ": "
                        + previous.name() + ", " + contract.name());
                }
            }
        }

        // Use an explicit DFS stack so deeply nested calls do not consume the Java call stack.
        final Deque<Frame> path = new ArrayDeque<>();
        // Track producers, not outputs: one pass can provide several results.
        final Set<PassContract> active = Collections.newSetFromMap(new IdentityHashMap<>());
        final Set<PassContract> completed = Collections.newSetFromMap(new IdentityHashMap<>());
        final List<Step> steps = new ArrayList<>();
        for (final ScopedResult result : List.copyOf(requested)) {
            push(result, producers, path, active, completed);
            while (!path.isEmpty()) {
                final Frame frame = path.getLast();
                if (frame.requires.hasNext()) {
                    final ScopedResult requirement = frame.requires.next();
                    final PassContract producer = push(requirement, producers, path, active, completed);
                    // Record the dependency even when the producer was already planned.
                    // Two required outputs of the same producer still mean one prerequisite.
                    frame.prerequisites.add(producer);
                } else {
                    path.removeLast();
                    active.remove(frame.contract);
                    completed.add(frame.contract);
                    // Postorder puts every producer before the passes that need it.
                    steps.add(new Step(frame.contract, List.copyOf(frame.prerequisites)));
                }
            }
        }
        return new PassPlan(steps);
    }

    private static PassContract push(
        final ScopedResult result, final Map<ScopedResult, PassContract> producers,
        final Deque<Frame> path, final Set<PassContract> active, final Set<PassContract> completed
    ) {
        final PassContract producer = producers.get(result);
        if (producer == null) {
            throw new IllegalArgumentException("No producer for " + describe(path, result));
        }
        if (!completed.contains(producer)) {
            // Only re-entry on the current path is a cycle; completed paths may converge.
            if (!active.add(producer)) {
                throw new IllegalArgumentException("Dependency cycle: " + describe(path, result)
                    + " (" + producer.name() + ")");
            }
            path.addLast(new Frame(result, producer));
        }
        return producer;
    }

    private static String describe(final Deque<Frame> path, final ScopedResult result) {
        final var chain = new StringJoiner(" -> ");
        for (final Frame frame : path) {
            chain.add(frame.result + " (" + frame.contract.name() + ")");
        }
        return chain.add(result.toString()).toString();
    }

    /** A pass and the exact producers that must finish before it can start. */
    record Step(PassContract contract, List<PassContract> prerequisites) {

        Step {
            prerequisites = List.copyOf(prerequisites);
        }
    }

    private static final class Frame {

        private final ScopedResult result;
        private final PassContract contract;
        private final Iterator<ScopedResult> requires;
        private final Set<PassContract> prerequisites = new LinkedHashSet<>();

        Frame(final ScopedResult result, final PassContract contract) {
            this.result = result;
            this.contract = contract;
            this.requires = contract.requires().iterator();
        }
    }
}
