/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.parser.cpp.CppPreprocessor;
import com.kniazkov.cpg.tree.StringSource;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Owns one parser instance's worker budget and admits independently coordinated runs.
 */
final class ParserExecution implements AutoCloseable {

    private final ParserConfiguration configuration;
    private final ExecutorService workers;
    private final Function<StringSource, CppPreprocessor.Snapshot> preprocessLexer;
    private final ThreadLocal<Boolean> worker = new ThreadLocal<>();
    private final ThreadLocal<Boolean> coordinator = new ThreadLocal<>();
    private final ReentrantLock lifecycle = new ReentrantLock();
    private final Condition drained = lifecycle.newCondition();

    private boolean closing;
    private int activeRuns;

    ParserExecution(final ParserConfiguration configuration) {
        this(configuration, CppPreprocessor::snapshot);
    }

    ParserExecution(final ParserConfiguration configuration,
                    final Function<StringSource, CppPreprocessor.Snapshot> preprocessLexer) {
        this.preprocessLexer = Objects.requireNonNull(preprocessLexer, "preprocessLexer");
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        final ThreadFactory factory = Executors.defaultThreadFactory();
        this.workers = Executors.newFixedThreadPool(configuration.maxWorkers(),
            task -> factory.newThread(() -> {
                worker.set(true);
                try {
                    task.run();
                } finally {
                    worker.remove();
                }
            }));
    }

    <T, E extends Exception> T run(final Run<T, E> operation) throws E {
        Objects.requireNonNull(operation, "operation");
        admit();
        final boolean alreadyCoordinating = Boolean.TRUE.equals(coordinator.get());
        coordinator.set(true);
        try {
            final var context = new ParseContext(configuration, this::submitWork, preprocessLexer);
            try {
                // The calling thread coordinates the run without occupying a worker.
                return operation.execute(context);
            } finally {
                context.finish();
            }
        } finally {
            if (!alreadyCoordinating) {
                coordinator.remove();
            }
            release();
        }
    }

    private void admit() {
        lifecycle.lock();
        try {
            if (closing) {
                throw new IllegalStateException("Parser execution is closing or closed");
            }
            activeRuns++;
        } finally {
            lifecycle.unlock();
        }
    }

    private void release() {
        lifecycle.lock();
        try {
            if (--activeRuns == 0) {
                drained.signalAll();
            }
        } finally {
            lifecycle.unlock();
        }
    }

    private void submitWork(final Runnable task) {
        if (Boolean.TRUE.equals(worker.get())) {
            // A nested stage must never sit in the same queue its worker is waiting for.
            task.run();
        } else {
            workers.execute(task);
        }
    }

    @Override
    public void close() {
        if (Boolean.TRUE.equals(coordinator.get()) || Boolean.TRUE.equals(worker.get())) {
            throw new IllegalStateException("Cannot close parser execution from one of its own runs");
        }
        lifecycle.lock();
        try {
            closing = true;
            while (activeRuns != 0) {
                drained.awaitUninterruptibly();
            }
        } finally {
            lifecycle.unlock();
        }
        // Accepted runs can submit dependent stages until they release their contexts.
        // Never hold the lifecycle lock while awaiting worker termination.
        workers.close();
    }

    @FunctionalInterface
    interface Run<T, E extends Exception> {

        T execute(ParseContext context) throws E;
    }
}
