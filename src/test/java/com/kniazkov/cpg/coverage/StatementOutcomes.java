/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;

/**
 * Records real JUnit node outcomes without treating a successful container as a passing test.
 */
final class StatementOutcomes implements TestExecutionListener {

    private final Map<TestIdentifier, Result> outcomes = new ConcurrentHashMap<>();

    @Override
    public void executionSkipped(final TestIdentifier id, final String reason) {
        outcomes.put(id, Result.SKIPPED);
    }

    @Override
    public void executionFinished(final TestIdentifier id, final TestExecutionResult result) {
        outcomes.put(id, switch (result.getStatus()) {
            case SUCCESSFUL -> Result.PASSED;
            case FAILED -> Result.FAILED;
            case ABORTED -> Result.ABORTED;
        });
    }

    Map<Class<?>, Counts> count(final TestPlan plan) {
        final Map<Class<?>, Counter> counters = new HashMap<>();
        for (final TestIdentifier root : plan.getRoots()) {
            for (final TestIdentifier id : plan.getDescendants(root)) {
                final Class<?> owner = groupFor(plan, id);
                if (owner != null) {
                    final Counter counter = counters.computeIfAbsent(owner, ignored -> new Counter());
                    final Result result = outcomes.getOrDefault(id, Result.NOT_RUN);
                    if (id.isTest()) {
                        counter.addLeaf(result);
                    }
                    if (id.isContainer() && result != Result.PASSED) {
                        counter.incompleteContainers.add(id);
                    }
                    for (var parent = plan.getParent(id); parent.isPresent();
                        parent = plan.getParent(parent.orElseThrow())) {
                        final TestIdentifier ancestor = parent.orElseThrow();
                        final Result outcome = outcomes.get(ancestor);
                        if (ancestor.isContainer() && outcome != null && outcome != Result.PASSED) {
                            counter.incompleteContainers.add(ancestor);
                        }
                    }
                }
            }
        }
        final Map<Class<?>, Counts> result = new HashMap<>();
        counters.forEach((type, counter) -> result.put(type, counter.snapshot()));
        return Map.copyOf(result);
    }

    private static Class<?> groupFor(final TestPlan plan, final TestIdentifier id) {
        for (var current = Optional.of(id); current.isPresent();
            current = plan.getParent(current.orElseThrow())) {
            final var source = current.orElseThrow().getSource();
            if (source.isPresent() && source.orElseThrow() instanceof ClassSource type) {
                final Class<?> candidate = type.getJavaClass();
                if (candidate.isAnnotationPresent(Statement.class)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    enum Result {
        PASSED, FAILED, SKIPPED, ABORTED, NOT_RUN
    }

    record Counts(int passed, int failed, int skipped, int aborted, int notRun, int incompleteContainers) {

        static final Counts EMPTY = new Counts(0, 0, 0, 0, 0, 0);

        boolean hasGaps() {
            return failed + skipped + aborted + notRun + incompleteContainers > 0;
        }
    }

    private static final class Counter {

        private int passed;
        private int failed;
        private int skipped;
        private int aborted;
        private int notRun;
        private final Set<TestIdentifier> incompleteContainers = new HashSet<>();

        void addLeaf(final Result result) {
            switch (result) {
                case PASSED -> passed++;
                case FAILED -> failed++;
                case SKIPPED -> skipped++;
                case ABORTED -> aborted++;
                case NOT_RUN -> notRun++;
            }
        }

        Counts snapshot() {
            return new Counts(passed, failed, skipped, aborted, notRun, incompleteContainers.size());
        }
    }
}
