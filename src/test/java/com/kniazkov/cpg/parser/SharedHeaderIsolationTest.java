/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisPipeline;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(40)
class SharedHeaderIsolationTest {
    private static final String INPUT = """
        #include "shared.h"
        #include "shared.h"
        int ENTRY() { return VALUE; }
        """;
    private static final String HEADER = """
        #pragma once
        #line LOC
        int FN() { log(__FILE__, __DATE__, __TIME__); return __LINE__; }
        """;
    private static final Instant JANUARY = Instant.parse("2003-01-02T03:04:05Z");
    private static final Instant DECEMBER = Instant.parse("2004-12-31T23:59:59Z");
    private static final Set<Relation> PREPROCESSING = EnumSet.of(
        Relation.HAS_DIRECTIVE, Relation.HAS_DIAGNOSTIC, Relation.HAS_LINE_MAPPING, Relation.FROM_INCLUDE,
        Relation.HAS_NESTED_INCLUDE, Relation.HAS_INACTIVE_CODE, Relation.HAS_MACRO_EXPANSION, Relation.HAS_MACRO_DEFINITION,
        Relation.NESTED_MACRO_EXPANSION, Relation.HAS_MACRO_TOKEN, Relation.HAS_MACRO_NAME, Relation.HAS_MACRO_PARAMETER,
        Relation.HAS_MACRO_INVOCATION, Relation.HAS_MACRO_ARGUMENT, Relation.HAS_MACRO_CLOSING, Relation.MACRO_TOKEN_ORIGIN,
        Relation.HAS_CONDITION_OPERAND, Relation.STRING_PART_ORIGIN, Relation.MACRO_ARGUMENT_ORIGIN);
    private static final Parser.ProjectInput A = input("a", "left", 16, 40, JANUARY, false);
    private static final Parser.ProjectInput B = input("b", "right", 8, 70, DECEMBER, false);

    @Test
    void sequentialParallelAndProjectRunsUseOnlySharedInputTokens() throws Exception {
        final var provider = new GatedProvider(HEADER);
        final var headerLexes = new AtomicInteger();
        try (var parser = parser(provider, 2, headerLexes);
            var callers = Executors.newFixedThreadPool(2)) {
            final var first = parser.parse(A.source(), A.options());
            final var second = parser.parse(B.source(), B.options());
            assertExpected(first, (TranslationUnit) first.root(), A, "left", 40, 16, "Jan  2 2003", "03:04:05");
            assertExpected(second, (TranslationUnit) second.root(), B, "right", 70, 8, "Dec 31 2004", "23:59:59");
            final var expected = List.of(unit(first, first.root()), unit(second, second.root()));
            assertEquals(2, headerLexes.get(), "independent calls own independent lexical caches");

            provider.beginOverlap();
            try {
                final var fa = callers.submit(() -> parser.parse(A.source(), A.options()));
                final var fb = callers.submit(() -> parser.parse(B.source(), B.options()));
                final var pa = fa.get(15, TimeUnit.SECONDS);
                final var pb = fb.get(15, TimeUnit.SECONDS);
                assertEquals(expected, List.of(unit(pa, pa.root()), unit(pb, pb.root())));
                assertEquals(expected, List.of(rootView(roundTrip(pa)), rootView(roundTrip(pb))));
            } finally {
                provider.endOverlap();
            }
            assertEquals(4, headerLexes.get());

            provider.beginOverlap();
            try {
                final var project = parser.parseProjectUnits(List.of(A, B));
                assertEquals(expected, unitViews(project));
                assertEquals(expected, unitViews(roundTrip(project)));
            } finally {
                provider.endOverlap();
            }
            assertEquals(5, headerLexes.get(), "one lexical snapshot for the header in the shared project run");
            assertEquals(2, provider.overlaps.get(), "each pair reached the provider at the same time");
            assertEquals(expected, List.of(unit(first, first.root()), unit(second, second.root())));
        }
    }

    @Test
    void oneWorkerCompletesAndShufflingInputsOnlyMovesWholeUnits() throws Exception {
        final var provider = new GatedProvider(HEADER);
        final var headerLexes = new AtomicInteger();
        try (var parser = parser(provider, 1, headerLexes)) {
            final var first = parser.parse(A.source(), A.options());
            final var second = parser.parse(B.source(), B.options());
            final var expected = List.of(rootView(first), rootView(second));
            final var ab = parser.parseProjectUnits(List.of(A, B));
            final var ba = parser.parseProjectUnits(List.of(B, A));
            assertEquals(expected, unitViews(ab));
            assertEquals(expected.reversed(), unitViews(ba));
            assertEquals(expected.reversed(), unitViews(roundTrip(ba)));
            assertEquals(4, headerLexes.get(), "each project caches the header once, regardless of input order");
            assertEquals(0, provider.overlaps.get());
        }
    }

    @Test
    void onlyTheFaultingUnitIsIncompleteAndLaterSuccessDoesNotModifyOldGraphs() throws Exception {
        final var provider = new GatedProvider(HEADER + """
            #ifdef FAULT
            #include <sdk.h>
            #if SDK_ENABLED
            int optional();
            #else
            int selected() { return 23; }
            #endif
            #error only_a
            #endif
            """);
        final var headerLexes = new AtomicInteger();
        final var faultyA = input("a", "left", 16, 40, JANUARY, true);
        try (var parser = parser(provider, 2, headerLexes)) {
            final var ok = parser.parseProjectUnits(List.of(A, B));
            final var baseline = unitViews(ok);
            final var faulty = parser.parseProjectUnits(List.of(faultyA, B));
            final var faultBefore = unitViews(faulty);
            final var faultJson = roundTrip(faulty);
            assertEquals(faultBefore, unitViews(faultJson));
            assertEquals(baseline.getLast(), faultBefore.getLast());
            for (final var graph : List.of(faulty, faultJson)) {
                final var units = ((Project) graph.root()).translationUnits();
                final var aFunctions = units.getFirst().functions();
                final var bFunctions = units.getLast().functions();
                assertEquals(List.of("left", "selected", "a"), aFunctions.stream().map(f -> f.name()).toList());
                assertEquals(List.of("right", "b"), bFunctions.stream().map(f -> f.name()).toList());
                assertTrue(graph.property(aFunctions.get(1), Properties.MAY_BE_ABSENT).orElse(false));
                assertTrue(bFunctions.stream().noneMatch(f -> graph.property(f, Properties.MAY_BE_ABSENT).orElse(false)));
                assertEquals(1, directives(graph, units.getFirst(), DirectiveOccurrence.Outcome.INCLUDE_MISSING_ALLOWED));
                assertEquals(0, directives(graph, units.getLast(), DirectiveOccurrence.Outcome.INCLUDE_MISSING_ALLOWED));
                assertEquals(1, directives(graph, units.getFirst(), DirectiveOccurrence.Outcome.INCLUDE_SKIPPED_PRAGMA_ONCE));
                assertEquals(1, directives(graph, units.getLast(), DirectiveOccurrence.Outcome.INCLUDE_SKIPPED_PRAGMA_ONCE));
                assertEquals(List.of("only_a"), DiagnosticCollector.findings(graph).stream()
                    .filter(f -> f.diagnostic().code().equals("preprocessing.errorDirective"))
                    .flatMap(f -> f.diagnostic().parameters().stream()).toList());
            }
            assertEquals(baseline, unitViews(parser.parseProjectUnits(List.of(A, B))));
            assertEquals(baseline, unitViews(ok));
            assertEquals(faultBefore, unitViews(faulty));
            assertEquals(3, headerLexes.get(), "successful, faulty and repeated runs each begin with a fresh cache");
        }
    }

    private static void assertExpected(final Graph graph, final TranslationUnit unit, final Parser.ProjectInput input,
                                       final String headerFunction, final int line, final int value,
                                       final String date, final String time) {
        assertEquals(List.of(headerFunction, input.source().name().substring(0, 1)), unit.functions().stream().map(f -> f.name()).toList());
        assertEquals(List.of(line, value).stream().sorted().toList(), LineMappingTest.integers(graph));
        final var presumed = PresumedLocations.fragment(graph, unit.functions().getFirst()).orElseThrow();
        final var physical = unit.functions().getFirst().fragment().orElseThrow();
        assertEquals("shared.h", physical.source().name());
        assertEquals(3, physical.begin().line());
        assertEquals(input.source().name().substring(0, 1) + ".dsl", presumed.source().name());
        assertEquals(line, presumed.begin().line());
        assertEquals(List.of(presumed.source().name(), date, time).stream().sorted().toList(), PredefinedLocationTest.strings(graph));
        assertEquals(1, directives(graph, unit, DirectiveOccurrence.Outcome.INCLUDE_RESOLVED));
        assertEquals(1, directives(graph, unit, DirectiveOccurrence.Outcome.INCLUDE_SKIPPED_PRAGMA_ONCE));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
    }

    private static int directives(final Graph graph, final Node unit, final DirectiveOccurrence.Outcome outcome) {
        return (int) graph.edges(unit).stream().filter(e -> e.relation() == Relation.HAS_DIRECTIVE)
            .map(e -> (DirectiveOccurrence) e.node()).filter(d -> d.outcome() == outcome).count();
    }

    private static Parser.ProjectInput input(final String entry, final String function, final int value, final int line,
                                             final Instant time, final boolean faulty) {
        final var definitions = new java.util.ArrayList<>(List.of(
            "ENTRY=" + entry, "FN=" + function, "VALUE=" + value, "LOC=" + line + " \"" + entry + ".dsl\""));
        if (faulty) {
            definitions.add("FAULT=1");
        }
        final var options = new TranslationUnitOptions(Path.of(""), List.of(), definitions.stream()
            .map(TranslationUnitOptions.MacroOperation::define).toList(), Map.of(),
            TranslationUnitOptions.DEFAULT_MAX_INCLUDE_DEPTH, faulty ? Set.of("sdk.h") : Set.of()).withTranslationInstant(time);
        return new Parser.ProjectInput(new StringSource(entry + ".cpp", INPUT), options);
    }

    private static Parser parser(final SourceProvider provider, final int workers, final AtomicInteger headerLexes) {
        final var config = ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).maxWorkers(workers).build();
        return new Parser(config, AnalysisPipeline.forLanguage(Language.CPP03), ignored -> { }, source -> {
            if (source.name().equals("shared.h")) {
                headerLexes.incrementAndGet();
            }
            return CppPreprocessor.snapshot(source);
        });
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }

    private static List<Map<Object, Integer>> unitViews(final Graph graph) {
        return ((Project) graph.root()).translationUnits().stream().map(n -> unit(graph, n)).toList();
    }

    private static Map<Object, Integer> rootView(final Graph graph) {
        return unit(graph, graph.root());
    }

    private record Location(String name, Position begin, Position end) { }
    private record Vertex(String type, Location physical, Location presumed, Map<String, Object> properties) { }
    private record Link(Vertex from, String relation, int index, Vertex to) { }

    /** Compare the syntax and preprocessing subgraph of one unit, not unstable node IDs or project scopes. */
    private static Map<Object, Integer> unit(final Graph graph, final Node unit) {
        final var counts = new HashMap<Object, Integer>();
        final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        final var work = new ArrayDeque<Node>();
        work.add(unit);
        while (!work.isEmpty()) {
            final var node = work.removeFirst();
            if (!seen.add(node)) {
                continue;
            }
            final var from = vertex(graph, node);
            counts.merge(from, 1, Integer::sum);
            for (final var role : node.type().children()) {
                final var children = node.children(role.tag());
                for (int index = 0; index < children.size(); index++) {
                    final var child = children.get(index);
                    counts.merge(new Link(from, "child:" + role.tag(), index, vertex(graph, child)), 1, Integer::sum);
                    work.add(child);
                }
            }
            for (final var edge : graph.edges(node)) {
                if (PREPROCESSING.contains(edge.relation())) {
                    counts.merge(new Link(from, edge.relation().name(), -1, vertex(graph, edge.node())), 1, Integer::sum);
                    work.add(edge.node());
                }
            }
        }
        return counts;
    }

    private static Vertex vertex(final Graph graph, final Node node) {
        final var props = new TreeMap<String, Object>();
        graph.properties(node).forEach((key, value) -> props.put(key.name(), value));
        final var physical = node.fragment().map(r -> new Location(r.source().name(), r.begin(), r.end())).orElse(null);
        final var presumed = PresumedLocations.fragment(graph, node)
            .map(r -> new Location(r.source().name(), r.begin(), r.end())).orElse(null);
        return new Vertex(node.type().name(), physical, presumed, props);
    }

    private static final class GatedProvider implements SourceProvider {
        private final AtomicInteger overlaps = new AtomicInteger();
        private final AtomicReference<CyclicBarrier> gate = new AtomicReference<>();
        private final SourceProvider backing;

        GatedProvider(final String header) {
            backing = SourceProvider.inMemory(Map.of("shared.h", header));
        }

        void beginOverlap() {
            // Only the first read in each unit proves overlap; once is an execution decision, not a read-count promise.
            assertTrue(gate.compareAndSet(null, new CyclicBarrier(2, () -> {
                overlaps.incrementAndGet();
                gate.set(null);
            })));
        }

        void endOverlap() {
            gate.set(null);
        }

        @Override
        public java.util.Optional<StringSource> read(final String path) throws IOException {
            final var current = gate.get();
            if (current != null && path.equals("shared.h")) {
                try {
                    current.await(10, TimeUnit.SECONDS);
                } catch (final InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while waiting for the second header read", interrupted);
                } catch (final java.util.concurrent.BrokenBarrierException | java.util.concurrent.TimeoutException failure) {
                    throw new IOException("Header reads did not overlap", failure);
                }
            }
            return backing.read(path);
        }
    }
}
