/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class ParserConcurrencyIntegrationTest {

    private static final StringSource BROKEN =
        new StringSource("same.cpp", "int sample() { int value = 17; return value; 1 + ; }");
    private static final StringSource HEALTHY =
        new StringSource("same.cpp", "int sample() { int value = 41; return value;       }");

    @Test
    void workerCountsPreserveProjectOrderStructureFactsDiagnosticsAndExactJson() throws Exception {
        final var inputs = List.of(BROKEN, HEALTHY, counter());
        final Snapshot baseline;
        final Snapshot standalone;
        try (var parser = new Parser(configuration(1).build())) {
            final var graph = parser.parseProject(inputs);
            assertProject(graph);
            baseline = snapshot(graph);
            standalone = snapshot(parser.parse(inputs.getLast()));
        }
        for (final int workers : List.of(2, 5)) {
            try (var parser = new Parser(configuration(workers).build())) {
                for (int repeat = 0; repeat < 3; repeat++) {
                    final var graph = parser.parseProject(inputs);
                    assertProject(graph);
                    assertEquals(baseline, snapshot(graph));
                    assertEquals(standalone, snapshot(parser.parse(inputs.getLast())));
                }
            }
        }
    }

    @Test
    void overlappingCallsWithTheSameSourceNameStayIsolatedIncludingTheNextRun() throws Exception {
        final var admitted = new CyclicBarrier(2);
        final var visits = new AtomicInteger();
        try (var parser = new Parser(configuration(2).build(), pass -> {
            if (pass.equals("resolve-alternatives") && visits.getAndIncrement() < 2) {
                try {
                    admitted.await(10, TimeUnit.SECONDS);
                } catch (final Exception failure) {
                    throw new AssertionError("Both real parse calls must be admitted", failure);
                }
            }
        }); var callers = Executors.newFixedThreadPool(2)) {
            final var broken = callers.submit(() -> parser.parse(BROKEN));
            final var healthy = callers.submit(() -> parser.parse(HEALTHY));
            final var badGraph = broken.get(10, TimeUnit.SECONDS);
            final var goodGraph = healthy.get(10, TimeUnit.SECONDS);
            assertSample(badGraph, unit(badGraph), 17);
            assertSample(goodGraph, unit(goodGraph), 41);
            assertEquals(1, diagnostics(badGraph).size());
            assertEquals(Diagnostic.Phase.SYNTAX, diagnostics(badGraph).getFirst().phase());
            assertTrue(diagnostics(goodGraph).isEmpty());

            final var next = parser.parse(HEALTHY);
            assertSample(next, unit(next), 41);
            assertTrue(diagnostics(next).isEmpty());
            assertEquals(snapshot(goodGraph), snapshot(next));
        }
    }

    @Test
    void closingDuringRealAnalysisDrainsDependentPassesWithinOneSharedWorkerPool() throws Exception {
        final int budget = 2;
        final var admitted = new CyclicBarrier(2);
        final var scopesStarted = new CountDownLatch(budget);
        final var releaseScopes = new CountDownLatch(1);
        final var workers = ConcurrentHashMap.<Thread>newKeySet();
        final var active = new AtomicInteger();
        final var peak = new AtomicInteger();
        final Map<String, AtomicInteger> visits = new ConcurrentHashMap<>();
        final var config = configuration(budget).sourceProvider(path -> switch (path) {
            case "broken" -> Optional.of(BROKEN);
            case "healthy" -> Optional.of(HEALTHY);
            default -> Optional.empty();
        }).build();

        try (var callers = Executors.newFixedThreadPool(2);
             var parser = new Parser(config, pass -> {
                 if (pass.equals("resolve-alternatives")) {
                     // This hook runs on the caller, not in the shared pool.
                     try {
                         admitted.await(10, TimeUnit.SECONDS);
                     } catch (final Exception failure) {
                         throw new AssertionError("Both parses must enter analysis", failure);
                     }
                     return;
                 }

                 workers.add(Thread.currentThread());
                 visits.computeIfAbsent(pass, ignored -> new AtomicInteger()).incrementAndGet();
                 peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                 try {
                     if (pass.equals("build-lexical-scopes")) {
                         scopesStarted.countDown();
                         await(releaseScopes);
                     }
                 } finally {
                     active.decrementAndGet();
                 }
             })) {
            final var project = callers.submit(() -> parser.parseProjectPaths(List.of("broken", "healthy")));
            final var single = callers.submit(() -> parser.parsePath("healthy"));
            final var close = new FutureTask<Void>(parser::close, null);
            final var closer = new Thread(close, "parser-close-regression");
            try {
                await(scopesStarted);
                assertEquals(budget, active.get());
                assertEquals(budget, workers.size());
                closer.start();
                awaitDrainWait(closer);
                assertFalse(project.isDone());
                assertFalse(single.isDone());
                assertFalse(visits.containsKey("materialize-data-flow"));
            } finally {
                releaseScopes.countDown();
            }
            close.get(10, TimeUnit.SECONDS);
            final var projectGraph = project.get(10, TimeUnit.SECONDS);
            final var singleGraph = single.get(10, TimeUnit.SECONDS);
            assertEquals(budget, peak.get());
            assertEquals(budget, workers.size());
            assertEquals(0, active.get());
            assertEquals(2, visits.get("index-declarations").get());
            assertEquals(3, visits.get("type-declarations").get());
            assertEquals(2, visits.get("materialize-data-flow").get());
            for (final var worker : workers) {
                worker.join(TimeUnit.SECONDS.toMillis(10));
                assertFalse(worker.isAlive(), worker::getName);
            }
            assertThrows(IllegalStateException.class, () -> parser.parse(HEALTHY));
            final var units = assertInstanceOf(Project.class, projectGraph.root()).translationUnits();
            assertSample(projectGraph, units.getFirst(), 17);
            assertSample(projectGraph, units.getLast(), 41);
            assertSample(singleGraph, unit(singleGraph), 41);
            assertFalse(GraphSerializer.serialize(projectGraph).isBlank());
            assertFalse(GraphSerializer.serialize(singleGraph).isBlank());
        }
    }

    private static void assertProject(final Graph graph) {
        final var units = assertInstanceOf(Project.class, graph.root()).translationUnits();
        assertEquals(3, units.size());
        assertSample(graph, units.getFirst(), 17);
        assertSample(graph, units.get(1), 41);
        assertEquals("main", units.getLast().functions().getFirst().name());
        assertEquals(1, diagnostics(graph).size());
        final var diagnostic = diagnostics(graph).getFirst();
        assertEquals(Diagnostic.Phase.SYNTAX, diagnostic.phase());
        assertEquals("same.cpp", diagnostic.fragment().orElseThrow().source().name());
        assertEquals(BROKEN.text().indexOf(';', BROKEN.text().indexOf("1 +")), diagnostic.fragment()
            .orElseThrow().begin().offset());
        assertEquals(2, graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
            .filter(edge -> edge.relation() == Relation.CALLS).count());
    }

    private static void assertSample(final Graph graph, final TranslationUnit unit, final int value) {
        assertEquals("same.cpp", unit.fragment().orElseThrow().source().name());
        final var function = unit.functions().getFirst();
        assertEquals("sample", function.name());
        final var statements = function.body().statements();
        final var declaration = assertInstanceOf(Declaration.class, statements.getFirst()).declarators().getFirst();
        final var literal = assertInstanceOf(IntegerLiteral.class, declaration.initializer().orElseThrow());
        assertEquals(value, literal.value());
        assertEquals(value, graph.property(literal, Properties.CONSTANT_VALUE).orElseThrow());
        final var read = assertInstanceOf(Return.class, statements.get(1)).expression().orElseThrow();
        final var binding = graph.edges(read).stream().filter(edge -> edge.relation() == Relation.REFERS_TO).toList();
        assertEquals(1, binding.size());
        assertSame(declaration, binding.getFirst().node());
        assertEquals(Set.of(declaration), graph.incoming(read, Relation.DFG_READ));
    }

    private static Snapshot snapshot(final Graph graph) {
        // Preserve tree role/order; properties and edge signatures compare by stable values, not node identity.
        final var rows = orderedTree(graph.root()).map(node -> new TreeRow(site(node),
            node.type().children().stream().map(ChildDescriptor::tag).sorted().map(tag -> new Role(tag,
                node.children(tag).stream().map(ParserConcurrencyIntegrationTest::site).toList())).toList(),
            graph.properties(node).entrySet().stream().map(entry -> entry.getKey().name() + "=" + entry.getValue())
                .sorted().toList(),
            graph.edges(node).stream().map(edge -> edge.relation() + ":" + site(edge.node())).sorted().toList()))
            .toList();
        final var problems = diagnostics(graph).stream().map(node -> node.phase() + ":" + node.code() + ":" + site(node)).sorted().toList();
        return new Snapshot(rows, problems, GraphSerializer.serialize(graph));
    }

    private static Stream<Node> orderedTree(final Node node) {
        final var descendants = node.type().children().stream().map(ChildDescriptor::tag).sorted()
            .flatMap(role -> node.children(role).stream()).flatMap(ParserConcurrencyIntegrationTest::orderedTree);
        return Stream.concat(Stream.of(node), descendants);
    }

    private static String site(final Node node) {
        return node.type().name() + node.fragment().map(fragment ->
            ":" + fragment.source().name() + ":" + fragment.begin() + ":" + fragment.end()).orElse("");
    }

    private static List<Diagnostic> diagnostics(final Graph graph) {
        return graph.nodes().stream().filter(Diagnostic.class::isInstance).map(Diagnostic.class::cast).toList();
    }

    private static TranslationUnit unit(final Graph graph) {
        return assertInstanceOf(TranslationUnit.class, graph.root());
    }

    private static StringSource counter() throws Exception {
        try (var stream = ParserConcurrencyIntegrationTest.class.getResourceAsStream("/fixtures/cpp/03/Counter.cpp")) {
            if (stream == null) {
                throw new IllegalStateException("Missing shared Counter.cpp fixture");
            }
            return new StringSource("Counter.cpp", new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static ParserConfiguration.Builder configuration(final int workers) {
        return ParserConfiguration.builder(Language.CPP03).maxWorkers(workers);
    }

    private static void await(final CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS), "Test stage did not reach its barrier");
        } catch (final InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError(failure);
        }
    }

    private static void awaitDrainWait(final Thread closer) {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        // Accepted parses are held at their barriers, so the dedicated closer can only wait for their drain.
        while (closer.getState() != Thread.State.WAITING && closer.isAlive() && System.nanoTime() - deadline < 0) {
            LockSupport.parkNanos(100_000);
        }
        assertEquals(Thread.State.WAITING, closer.getState());
    }

    private record Role(String name, List<String> children) { }

    private record TreeRow(String site, List<Role> roles, List<String> properties, List<String> edges) { }

    private record Snapshot(List<TreeRow> rows, List<String> diagnostics, String json) { }
}
