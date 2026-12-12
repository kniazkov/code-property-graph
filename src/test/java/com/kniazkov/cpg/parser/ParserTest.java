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

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.ParserPassFixture;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.cpp.CppParser;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class ParserTest {

    @Test
    void bothDefaultConstructorsProduceTheSameTreeAndKeepSourceNames() {
        final String code = "int main() { return 0; }";
        final var named = new StringSource("main.cpp", code);
        try (var byLanguage = new Parser(Language.CPP03);
             var byConfig = new Parser(ParserConfiguration.builder(Language.CPP03).build())) {
            final Graph graph = byLanguage.parse(code);
            assertEquals(GraphSerializer.serialize(graph), GraphSerializer.serialize(byConfig.parse(code)));
            assertEquals("", graph.root().fragment().orElseThrow().source().name());

            final Graph namedGraph = byConfig.parse(named);
            assertSame(named, namedGraph.root().fragment().orElseThrow().source());
            final var main = ((TranslationUnit) namedGraph.root()).functions().getFirst();
            assertSame(namedGraph.root(), namedGraph.parent(main).orElseThrow());
            assertSame(main, namedGraph.parent(main.body()).orElseThrow());
        }
    }

    @Test
    void defaultAndSelectedAnalysisRunThePlanButSyntaxOnlyDoesNotBindIt() {
        final var catalogs = new AtomicInteger();
        final var pipeline = ParserPassFixture.pipeline(catalogs::incrementAndGet,
            (graph, writer) -> writer.addProperty(graph.root(), ParserPassFixture.FIRST, 4),
            (graph, writer) -> writer.addProperty(graph.root(), ParserPassFixture.SECOND,
                graph.property(graph.root(), ParserPassFixture.FIRST).orElseThrow() + 1));
        try (var full = new Parser(config().build(), pipeline);
             var selected = new Parser(config().analysis(AnalysisResult.CFG).build(), pipeline);
             var syntax = new Parser(config().syntaxOnly().build(), pipeline)) {
            final Graph graph = full.parse("void f() {}");
            final Graph selectedGraph = selected.parse("void f() {}");
            final Graph tree = syntax.parse("void f() {}");
            assertEquals(Optional.of(5), graph.property(graph.root(), ParserPassFixture.SECOND));
            assertEquals(GraphSerializer.serialize(graph), GraphSerializer.serialize(selectedGraph));
            assertTrue(tree.properties(tree.root()).isEmpty());
            assertSame(tree.root(), tree.parent(((TranslationUnit) tree.root()).functions().getFirst()).orElseThrow());
            assertEquals(2, catalogs.get());
        }
    }

    @Test
    void overlappingPathReadsWithOneNameStayIndependent() throws Exception {
        final var barrier = new CyclicBarrier(2);
        final SourceProvider provider = path -> {
            try {
                barrier.await(5, TimeUnit.SECONDS);
            } catch (final Exception failure) {
                throw new IOException("Test reads did not overlap", failure);
            }
            return Optional.of(new StringSource("same.cpp", "void " + path + "() {}"));
        };
        try (var parser = new Parser(config().sourceProvider(provider).build());
             var callers = Executors.newFixedThreadPool(2)) {
            final var left = callers.submit(() -> parser.parsePath("left"));
            final var right = callers.submit(() -> parser.parsePath("right"));
            final var a = (TranslationUnit) left.get(5, TimeUnit.SECONDS).root();
            final var b = (TranslationUnit) right.get(5, TimeUnit.SECONDS).root();
            assertEquals("left", a.functions().getFirst().name());
            assertEquals("right", b.functions().getFirst().name());
            assertNotSame(a, b);
            assertEquals("same.cpp", a.fragment().orElseThrow().source().name());
            assertEquals("same.cpp", b.fragment().orElseThrow().source().name());
        }
    }

    @Test
    void closeWaitsForTheAdmittedRunAndItsDependentPasses() throws Exception {
        final var entered = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var pipeline = ParserPassFixture.pipeline(() -> {},
            (graph, writer) -> {
                entered.countDown();
                assertTrue(release.await(5, TimeUnit.SECONDS));
                writer.addProperty(graph.root(), ParserPassFixture.FIRST, 1);
            },
            (graph, writer) -> writer.addProperty(graph.root(), ParserPassFixture.SECOND,
                graph.property(graph.root(), ParserPassFixture.FIRST).orElseThrow() + 1));
        final Graph graph;
        try (var parser = new Parser(config().build(), pipeline)) {
            final var parsing = new FutureTask<>(() -> parser.parse("void f() {}"));
            Thread.ofPlatform().start(parsing);
            final var closing = new FutureTask<Void>(() -> { parser.close(); return null; });
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                final Thread closer = Thread.ofPlatform().start(closing);
                // Wait until close is actually draining, rather than relying on thread start order.
                final long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (closer.getState() != Thread.State.WAITING && !closing.isDone() && System.nanoTime() < limit) {
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
                }
                assertEquals(Thread.State.WAITING, closer.getState());
                assertFalse(closing.isDone());
                assertThrows(IllegalStateException.class, () -> parser.parse("void late() {}"));
            } finally {
                release.countDown();
            }
            graph = parsing.get(5, TimeUnit.SECONDS);
            closing.get(5, TimeUnit.SECONDS);
            parser.close();
        }
        assertEquals(Optional.of(2), graph.property(graph.root(), ParserPassFixture.SECOND));
        final String json = GraphSerializer.serialize(graph);
        assertEquals(json, GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(json)));
    }

    @Test
    void failuresDoNotPreventASecondRun() {
        final var counter = new AtomicInteger();
        final var pipeline = ParserPassFixture.pipeline(() -> {},
            (graph, writer) -> {
                if (counter.getAndIncrement() == 0) {
                    throw new IllegalArgumentException("Controlled failure");
                }
                writer.addProperty(graph.root(), ParserPassFixture.FIRST, 1);
            }, (graph, writer) -> writer.addProperty(graph.root(), ParserPassFixture.SECOND, 2));
        try (var parser = new Parser(config().build(), pipeline)) {
            assertThrows(IOException.class, () -> parser.parsePath("missing.cpp"));
            assertThrows(CppParser.SyntaxException.class, () -> parser.parse("int bad("));
            final var error = assertThrows(IllegalStateException.class, () -> parser.parse("void f() {}"));
            assertEquals("Controlled failure", error.getCause().getMessage());
            final Graph ok = parser.parse("void g() {}");
            assertEquals(Optional.of(2), ok.property(ok.root(), ParserPassFixture.SECOND));
        }
    }

    private static ParserConfiguration.Builder config() {
        return ParserConfiguration.builder(Language.CPP03).maxWorkers(1);
    }
}
