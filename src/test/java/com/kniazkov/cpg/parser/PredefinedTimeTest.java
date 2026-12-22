/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.MacroOrigin;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PredefinedTimeTest {
    static final Instant JANUARY = Instant.parse("2003-01-02T03:04:05Z");
    static final Instant DECEMBER = Instant.parse("2004-12-31T23:59:59Z");
    static final String USE = "log(__DATE__, __TIME__, __FILE__, __cplusplus, __STDC__); return __LINE__;";

    @Nested
    @Statement(corpus = "cpp/03", id = "16.8/1", title = "Predefined Macro Names")
    class PredefinedMacroNames {
        @Test
        void allNamesHaveTheRequiredValuesAndSpellingBeforeInAndAfterHeaderAndThroughJson() throws Exception {
            final var provider = SourceProvider.inMemory(Map.of("clock.h", "#line 70 \"clock.dsl\"\nint inside() { "
                + USE + " }\n"));
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
                final var original = parser.parse(new StringSource("main.cpp", "int before() { " + USE
                    + " }\n#include \"clock.h\"\n#line 30 \"main.dsl\"\nint after() { " + USE + " }\n"), options(JANUARY));
                for (final var graph : List.of(original, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    assertEquals(List.of("03:04:05", "03:04:05", "03:04:05",
                            "Jan  2 2003", "Jan  2 2003", "Jan  2 2003", "clock.dsl", "main.cpp", "main.dsl"),
                        strings(graph));
                    assertEquals(List.of(1, 1, 1, 1, 30, 70, 199711, 199711, 199711), LineMappingTest.integers(graph));
                    assertTrue(graph.nodes().stream().filter(StringLiteral.class::isInstance).map(StringLiteral.class::cast)
                        .noneMatch(StringLiteral::wide));
                    final var expected = Map.of("__DATE__", List.of("\"Jan  2 2003\""),
                        "__TIME__", List.of("\"03:04:05\""), "__FILE__", List.of("\"clock.dsl\"", "\"main.cpp\"", "\"main.dsl\""),
                        "__LINE__", List.of("1", "30", "70"), "__cplusplus", List.of("199711L"), "__STDC__", List.of("1"));
                    for (final var entry : expected.entrySet()) {
                        final var expansions = graph.nodes().stream().filter(n -> n.type() == MacroOrigin.MacroExpansion.TYPE)
                            .filter(n -> named(graph, n).equals(entry.getKey())).toList();
                        assertEquals(3, expansions.size(), entry.getKey());
                        assertEquals(List.of("clock.h:2", "main.cpp:1", "main.cpp:4"), expansions.stream().map(n -> {
                            final var range = n.fragment().orElseThrow();
                            return range.source().name() + ":" + range.begin().line();
                        }).sorted().toList());
                        assertEquals(entry.getValue(), expansions.stream()
                            .map(n -> named(graph, target(graph, n, Relation.HAS_MACRO_TOKEN))).distinct().sorted().toList());
                        for (final var expansion : expansions) {
                            final var def = target(graph, expansion, Relation.HAS_MACRO_DEFINITION);
                            assertEquals("builtIn", graph.property(def, MacroOrigin.MACRO_KIND).orElseThrow());
                            assertTrue(def.fragment().isEmpty());
                        }
                    }
                }
                final var anonymous = parser.parse(new StringSource("int f() { " + USE + " }"), options(DECEMBER));
                assertEquals(List.of("", "23:59:59", "Dec 31 2004"), strings(anonymous));
                assertEquals(List.of(1, 1, 199711), LineMappingTest.integers(anonymous));
            }
        }
    }

    @Nested
    @Statement(corpus = "cpp/03", id = "16.8/2", title = "Stability of Predefined Values")
    class StabilityOfPredefinedValues {
        @Test
        void capturesOneClockReadingPerUnitAndFixedInstantBypassesTheClock() {
            final var reads = new AtomicInteger();
            final Clock clock = new Clock() {
                @Override public ZoneId getZone() { return ZoneId.of("Pacific/Honolulu"); }
                @Override public Clock withZone(final ZoneId zone) { throw new AssertionError("Do not change the clock zone"); }
                @Override public Instant instant() { return DECEMBER.plusSeconds(reads.getAndIncrement()); }
            };
            final var provider = SourceProvider.inMemory(Map.of("clock.h", "int inside() { " + USE + " }"));
            final var source = new StringSource("main.cpp", "int before() { " + USE
                + " }\n#include \"clock.h\"\nint after() { " + USE + " }");
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider)
                .translationClock(clock).build())) {
                assertStable(parser.parse(source), "Dec 31 2004", "23:59:59");
                assertEquals(1, reads.get());
                assertStable(parser.parse(source), "Jan  1 2005", "00:00:00");
                assertEquals(2, reads.get());
                assertStable(parser.parse(source, options(JANUARY)), "Jan  2 2003", "03:04:05");
                assertStable(parser.parse(source, options(JANUARY)), "Jan  2 2003", "03:04:05");
                assertEquals(2, reads.get());
            }
        }
    }

    @Test
    void concurrentCallsWithDistinctInstantsNeverShareTimeState() throws Exception {
        final var start = new CyclicBarrier(2);
        final var source = new StringSource("int f() { " + USE + " }");
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .translationClock(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)).build());
            var pool = Executors.newFixedThreadPool(2)) {
            final var a = pool.submit(() -> { start.await(10, TimeUnit.SECONDS); return parser.parse(source, options(JANUARY)); });
            final var b = pool.submit(() -> { start.await(10, TimeUnit.SECONDS); return parser.parse(source, options(DECEMBER)); });
            assertEquals(List.of("", "03:04:05", "Jan  2 2003"), strings(a.get(15, TimeUnit.SECONDS)));
            assertEquals(List.of("", "23:59:59", "Dec 31 2004"), strings(b.get(15, TimeUnit.SECONDS)));
        }
    }

    private static void assertStable(final Graph graph, final String date, final String time) {
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        assertEquals(List.of(1, 1, 1, 1, 1, 3, 199711, 199711, 199711), LineMappingTest.integers(graph));
        final var values = strings(graph);
        assertEquals(9, values.size());
        assertEquals(3, java.util.Collections.frequency(values, date));
        assertEquals(3, java.util.Collections.frequency(values, time));
        assertEquals(2, java.util.Collections.frequency(values, "main.cpp"));
        assertEquals(1, java.util.Collections.frequency(values, "clock.h"));
        assertEquals(3, graph.nodes().stream().filter(IntegerLiteral.class::isInstance)
            .filter(n -> graph.property(n, IntegerLiteral.SPELLING).orElse("").equals("199711L")).count());
    }

    private static TranslationUnitOptions options(final Instant instant) {
        return TranslationUnitOptions.DEFAULT.withTranslationInstant(instant);
    }

    private static List<String> strings(final Graph graph) {
        return graph.nodes().stream().filter(StringLiteral.class::isInstance).map(StringLiteral.class::cast)
            .map(StringLiteral::value).sorted().toList();
    }

    private static String named(final Graph graph, final Node node) {
        return graph.property(node, Properties.NAME).orElseThrow();
    }

    private static Node target(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(e -> e.relation() == relation).map(e -> e.node()).findFirst().orElseThrow();
    }
}
