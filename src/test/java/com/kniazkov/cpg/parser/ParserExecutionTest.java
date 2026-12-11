/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class ParserExecutionTest {

    @Test
    void tenConcurrentRunsShareEightWorkersAndKeepSeparateContexts() throws Exception {
        final var admitted = new CyclicBarrier(10);
        final var workersStarted = new CountDownLatch(8);
        final var release = new CountDownLatch(1);
        final var live = new AtomicInteger();
        final var peak = new AtomicInteger();
        final var contexts = ConcurrentHashMap.<ParseContext>newKeySet();
        final var threads = ConcurrentHashMap.<Thread>newKeySet();
        final var configuration = configuration(8);

        try (var execution = new ParserExecution(configuration);
             var callers = Executors.newFixedThreadPool(10)) {
            final List<Future<Integer>> results = new ArrayList<>();
            for (int index = 0; index < 10; index++) {
                final int expected = index;
                results.add(callers.submit(() -> execution.run(context -> {
                    assertSame(configuration, context.configuration());
                    contexts.add(context);
                    final var caller = Thread.currentThread();
                    admitted.await(5, TimeUnit.SECONDS);
                    return context.workers().submit(() -> {
                        final Thread current = Thread.currentThread();
                        assertNotSame(caller, current);
                        threads.add(current);
                        peak.accumulateAndGet(live.incrementAndGet(), Math::max);
                        try {
                            workersStarted.countDown();
                            await(release);
                            return expected;
                        } finally {
                            live.decrementAndGet();
                        }
                    }).get();
                })));
            }
            try {
                await(workersStarted);
                assertEquals(8, live.get());
                assertEquals(10, contexts.size());
            } finally {
                release.countDown();
            }
            for (int index = 0; index < results.size(); index++) {
                assertEquals(index, results.get(index).get(5, TimeUnit.SECONDS));
            }
            assertEquals(8, peak.get());
            assertEquals(8, threads.size());
        }
        // Executor termination can be signalled just before Thread.run returns.
        for (final Thread worker : threads) {
            worker.join(1_000);
            assertFalse(worker.isAlive());
        }
    }

    @Test
    void nestedBatchesCanRunInTheOnlyWorkerSlot() throws Exception {
        try (var execution = new ParserExecution(configuration(1))) {
            final Thread caller = Thread.currentThread();
            final var values = execution.run(context -> {
                final Callable<List<Integer>> outer = () -> {
                    final Thread owner = Thread.currentThread();
                    assertNotSame(caller, owner);
                    final List<Callable<Integer>> nested = List.of(
                        () -> { assertSame(owner, Thread.currentThread()); return 3; },
                        () -> { assertSame(owner, Thread.currentThread()); return 5; });
                    final var results = context.workers().invokeAll(nested);
                    return List.of(results.get(0).get(), results.get(1).get());
                };
                final Future<List<Integer>> result = context.workers().submit(outer);
                try {
                    return result.get(5, TimeUnit.SECONDS);
                } finally {
                    // If this regresses to a queued self-wait, let the fixture release the run.
                    result.cancel(true);
                }
            });
            assertEquals(List.of(3, 5), values);
        }
    }

    @Test
    void closeRejectsNewRunsButAllowsAdmittedRunToScheduleItsNextStage() throws Exception {
        final var started = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var stages = new AtomicInteger();
        try (var execution = new ParserExecution(configuration(1));
             var callers = Executors.newFixedThreadPool(3)) {
            final Future<Integer> result = callers.submit(() -> execution.run(context -> {
                context.workers().submit(() -> {
                    started.countDown();
                    await(release);
                    return stages.incrementAndGet();
                }).get();
                return context.workers().submit(stages::incrementAndGet).get();
            }));
            try {
                await(started);
                final var firstClose = callers.submit(execution::close);
                awaitRejection(execution);
                final var secondClose = callers.submit(execution::close);
                assertFalse(firstClose.isDone());
                assertFalse(result.isDone());
                release.countDown();

                assertEquals(2, result.get(5, TimeUnit.SECONDS));
                firstClose.get(5, TimeUnit.SECONDS);
                secondClose.get(5, TimeUnit.SECONDS);
                assertThrows(IllegalStateException.class, () -> execution.run(context -> 0));
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void failingRunDrainsItsOwnWorkWithoutClosingThePoolOrCancellingItsNeighbor() throws Exception {
        final var started = new CountDownLatch(2);
        final var release = new CountDownLatch(1);
        final var failingContext = new AtomicReference<ParseContext>();
        final var failure = new IllegalArgumentException("run failed");
        try (var execution = new ParserExecution(configuration(2));
             var callers = Executors.newFixedThreadPool(2)) {
            final Future<Integer> neighbor = callers.submit(() -> execution.run(context ->
                context.workers().submit(() -> {
                    started.countDown();
                    await(release);
                    return 3;
                }).get()));
            final Future<Integer> broken = callers.submit(() -> execution.run(context -> {
                failingContext.set(context);
                context.workers().submit(() -> {
                    started.countDown();
                    await(release);
                    return 0;
                });
                await(started);
                throw failure;
            }));
            try {
                await(started);
                assertFalse(broken.isDone());
                assertFalse(neighbor.isDone());
            } finally {
                release.countDown();
            }
            assertSame(failure, assertThrows(ExecutionException.class,
                () -> broken.get(5, TimeUnit.SECONDS)).getCause());
            assertEquals(3, neighbor.get(5, TimeUnit.SECONDS));
            assertTrue(failingContext.get().workers().isTerminated());
            assertThrows(RejectedExecutionException.class,
                () -> failingContext.get().workers().execute(() -> fail("finished run reused")));
            final int subsequent = execution.run(context -> context.workers().submit(() -> 9).get());
            assertEquals(9, subsequent);
        }
    }

    @Test
    void rejectsCloseFromOwnedWorkWithoutGettingStuck() throws Exception {
        try (var execution = new ParserExecution(configuration(1))) {
            execution.run(context -> {
                assertThrows(IllegalStateException.class, execution::close);
                context.workers().submit(() -> assertThrows(IllegalStateException.class, execution::close)).get();
                return null;
            });
        }
    }

    private static ParserConfiguration configuration(final int workers) {
        return ParserConfiguration.builder(Language.CPP03).maxWorkers(workers).build();
    }

    private static void await(final CountDownLatch latch) throws InterruptedException {
        assertTrue(latch.await(5, TimeUnit.SECONDS), "timed out waiting for test stage");
    }

    private static void awaitRejection(final ParserExecution execution) throws Exception {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() - deadline < 0) {
            try {
                execution.run(context -> null);
            } catch (final IllegalStateException closing) {
                return;
            }
            // Wait for close to acquire the admission lock, not for an assumed delay.
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
        fail("close did not stop admitting new runs");
    }
}
