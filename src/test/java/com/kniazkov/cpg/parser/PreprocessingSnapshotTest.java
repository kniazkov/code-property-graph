/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.kniazkov.cpg.analysis.AnalysisPipeline;
import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class PreprocessingSnapshotTest {
    private static final String TEXT = """
        #if MODE == 1
        #define SELECT first
        #error only_mode_one
        #else
        #define SELECT second
        #endif
        int SELECT();
        """;

    @Test
    void shareOnlyInputAcrossUnitsAndNeverAcrossPublicRuns() throws Exception {
        for (final int workers : List.of(1, 2)) {
            final var config = configuration(workers);
            final var count = new AtomicInteger();
            try (var parser = new Parser(config, AnalysisPipeline.forLanguage(Language.CPP03),
                ignored -> { }, source -> {
                    count.incrementAndGet();
                    return CppPreprocessor.snapshot(source);
                })) {
                final var inputs = List.of(input("shared.cpp", TEXT, "1"), input("shared.cpp", TEXT, "2"));
                final var graph = parser.parseProjectUnits(inputs);
                assertEquals(1, count.get());
                checkProject(graph);
                checkProject(parser.parseProjectUnits(inputs));
                final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
                final var restoredUnits = ((Project) restored.root()).translationUnits();
                assertEquals(List.of("first", "second"), restoredUnits.stream()
                    .map(unit -> unit.functions().getFirst().name()).toList());
                assertEquals(List.of(2), expansionDefinitionLines(restored, restoredUnits.getFirst()));
                assertEquals(List.of(5), expansionDefinitionLines(restored, restoredUnits.getLast()));
                assertEquals(2, count.get());
                assertEquals("second", ((TranslationUnit)
                    parser.parse(inputs.getLast().source(), inputs.getLast().options()).root()).functions().getFirst().name());
                assertEquals(3, count.get());
            }
        }
    }

    private static void checkProject(final Graph graph) {
        final var units = ((Project) graph.root()).translationUnits();
        final var first = units.getFirst();
        final var second = units.getLast();
        assertSame(first.fragment().orElseThrow().source(), second.fragment().orElseThrow().source());
        assertEquals("first", first.functions().getFirst().name());
        assertEquals("second", second.functions().getFirst().name());
        assertEquals(List.of("#define SELECT second"), inactive(graph, first));
        assertEquals(List.of("#define SELECT first\n#error only_mode_one"), inactive(graph, second));
        assertEquals(1, directiveDiagnostics(graph, first));
        assertEquals(0, directiveDiagnostics(graph, second));
        assertEquals(7, second.functions().getFirst().fragment().orElseThrow().begin().line());
        assertEquals(List.of(2), expansionDefinitionLines(graph, first));
        assertEquals(List.of(5), expansionDefinitionLines(graph, second));
    }

    private static List<Integer> expansionDefinitionLines(final Graph graph, final Node unit) {
        return graph.edges(unit).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_EXPANSION)
            .map(Edge::node).flatMap(expansion -> graph.edges(expansion).stream())
            .filter(edge -> edge.relation() == Relation.HAS_MACRO_DEFINITION).map(Edge::node)
            .map(definition -> definition.fragment().orElseThrow().begin().line()).toList();
    }

    @Test
    void concurrentContextGetsOneSnapshotPerNameAndTextAndFinishes() throws Exception {
        final var count = new AtomicInteger();
        final var previous = new AtomicReference<ParseContext>();
        final var source = new StringSource("same.cpp", TEXT);
        try (var execution = new ParserExecution(configuration(2), item -> {
            count.incrementAndGet();
            return CppPreprocessor.snapshot(item);
        })) {
            final var first = execution.run(context -> {
                previous.set(context);
                final var start = new CyclicBarrier(2);
                final var one = context.workers().submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return context.preprocessingTokens(source);
                });
                final var two = context.workers().submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return context.preprocessingTokens(new StringSource(source.name(), source.text()));
                });
                final var shared = one.get(5, TimeUnit.SECONDS);
                assertSame(shared, two.get(5, TimeUnit.SECONDS));
                assertSame(shared, context.preprocessingTokens(source));
                assertEquals(1, count.get());
                assertNotSame(shared, context.preprocessingTokens(new StringSource(source.name(), TEXT + "\n")));
                assertNotSame(shared, context.preprocessingTokens(new StringSource("elsewhere.cpp", TEXT)));
                assertEquals(3, count.get());
                return shared;
            });
            assertThrows(IllegalStateException.class, () -> previous.get().preprocessingTokens(source));
            assertNotSame(first, execution.run(context -> context.preprocessingTokens(source)));
            assertEquals(4, count.get());
        }
    }

    private static Parser.ProjectInput input(final String name, final String text, final String mode) {
        return new Parser.ProjectInput(new StringSource(name, text), new TranslationUnitOptions(Path.of(""), List.of(),
            List.of(TranslationUnitOptions.MacroOperation.define("MODE=" + mode))));
    }

    private static ParserConfiguration configuration(final int workers) {
        return ParserConfiguration.builder(Language.CPP03).maxWorkers(workers).build();
    }

    private static List<String> inactive(final Graph graph, final Node unit) {
        return graph.edges(unit).stream().filter(edge -> edge.relation() == Relation.HAS_INACTIVE_CODE).map(Edge::node)
            .map(node -> node.fragment().orElseThrow()).map(range -> range.source().text(range).strip()).toList();
    }

    private static long directiveDiagnostics(final Graph graph, final Node unit) {
        return graph.edges(unit).stream().filter(edge -> edge.relation() == Relation.HAS_DIRECTIVE).map(Edge::node)
            .flatMap(directive -> graph.edges(directive).stream())
            .filter(edge -> edge.relation() == Relation.HAS_DIAGNOSTIC).count();
    }
}
