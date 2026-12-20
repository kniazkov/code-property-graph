/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.tree.StringSource;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * One admitted run's configuration and worker view. Mutable run state belongs here,
 * not in the shared configuration or in the parser-wide executor.
 */
final class ParseContext {

    private final ParserConfiguration configuration;
    private final RunWorkers workers;
    private final TokenCache<CppLexer.Result> tokens = new TokenCache<>((language, source) -> switch (language) {
        case CPP03 -> CppLexer.lex(source);
    });

    private final TokenCache<CppPreprocessor.Snapshot> preprocessing;

    ParseContext(final ParserConfiguration configuration, final Executor delegate,
                 final Function<StringSource, CppPreprocessor.Snapshot> preprocessLexer) {
        this.configuration = configuration;
        this.workers = new RunWorkers(delegate);
        this.preprocessing = new TokenCache<>((language, source) -> switch (language) {
            case CPP03 -> preprocessLexer.apply(source);
        });
    }

    CppPreprocessor.Snapshot preprocessingTokens(final StringSource source) {
        return preprocessing.get(configuration.language(), source);
    }

    ParserConfiguration configuration() {
        return configuration;
    }

    /**
     * Borrows workers for synchronous stages in this run. Nested submissions on those
     * workers can execute inline. Only the parser instance can shut down the pool.
     */
    ExecutorService workers() {
        return workers;
    }

    /** Returns the shared lexical snapshot, before any per-unit preprocessing. */
    CppLexer.Result tokens(final StringSource source) {
        return tokens.get(configuration.language(), source);
    }

    TokenCursor<CppToken> tokenCursor(final StringSource source) {
        return new TokenCursor<>(tokens(source).tokens());
    }

    Optional<CppLexer.Result> tokensFromPath(final String path) throws IOException {
        // Absence and I/O failures are not lexical results and must not enter the cache.
        return SourceInputs.fromPath(path, configuration.sourceProvider()).map(this::tokens);
    }

    void finish() {
        workers.finish();
        // Accepted workers may still need tokens while finish is draining them.
        tokens.finish();
        preprocessing.finish();
    }

    private static final class RunWorkers extends AbstractExecutorService {

        private final Executor delegate;
        private final ReentrantLock lock = new ReentrantLock();
        private final Condition drained = lock.newCondition();

        private boolean finished;
        private int active;

        RunWorkers(final Executor delegate) {
            this.delegate = delegate;
        }

        @Override
        public void execute(final Runnable task) {
            Objects.requireNonNull(task, "task");
            lock.lock();
            try {
                if (finished) {
                    throw new RejectedExecutionException("Parse context has finished");
                }
                active++;
            } finally {
                lock.unlock();
            }
            // Account for the command until it actually returns, even if its Future is
            // cancelled before the worker stops. Finishing one run cannot affect another.
            final var work = new Work(task);
            try {
                delegate.execute(work);
            } catch (final RuntimeException | Error failure) {
                work.complete();
                throw failure;
            }
        }

        void finish() {
            lock.lock();
            try {
                finished = true;
                drained.signalAll();
                while (active != 0) {
                    drained.awaitUninterruptibly();
                }
            } finally {
                lock.unlock();
            }
        }

        @Override
        public void shutdown() {
            throw new UnsupportedOperationException("Parse context workers are borrowed");
        }

        @Override
        public List<Runnable> shutdownNow() {
            throw new UnsupportedOperationException("Parse context workers are borrowed");
        }

        @Override
        public boolean isShutdown() {
            lock.lock();
            try {
                return finished;
            } finally {
                lock.unlock();
            }
        }

        @Override
        public boolean isTerminated() {
            lock.lock();
            try {
                return finished && active == 0;
            } finally {
                lock.unlock();
            }
        }

        @Override
        public boolean awaitTermination(final long timeout, final TimeUnit unit) throws InterruptedException {
            long remaining = unit.toNanos(timeout);
            lock.lockInterruptibly();
            try {
                while (!finished || active != 0) {
                    if (remaining <= 0) {
                        return false;
                    }
                    remaining = drained.awaitNanos(remaining);
                }
                return true;
            } finally {
                lock.unlock();
            }
        }

        private final class Work implements Runnable {

            private final Runnable task;
            private boolean done;

            Work(final Runnable task) {
                this.task = task;
            }

            @Override
            public void run() {
                try {
                    task.run();
                } finally {
                    complete();
                }
            }

            void complete() {
                lock.lock();
                try {
                    // Inline work can throw through both run() and execute(); count it once.
                    if (!done) {
                        done = true;
                        if (--active == 0) {
                            drained.signalAll();
                        }
                    }
                } finally {
                    lock.unlock();
                }
            }
        }
    }
}
