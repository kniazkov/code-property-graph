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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.StringSource;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class ParserProjectTest {

    @Test
    void distinctSourcesKeepTheirOwnCoordinatesIdentityAndJsonOrder() throws Exception {
        final var left = new StringSource("left.cpp", "int same() { return 1; }");
        final var right = new StringSource("right.cpp", "\r\nint same() { return 2; }\r\n");
        try (var parser = new Parser(config(1).build())) {
            final var graph = parser.parseProject(List.of(left, right));
            final var project = (Project) graph.root();
            final var units = project.translationUnits();
            assertTrue(project.fragment().isEmpty());
            assertEquals(units, project.children(Identifiers.TRANSLATION_UNIT));
            assertTrue(project.children(Identifiers.FUNCTION).isEmpty());
            assertThrows(UnsupportedOperationException.class, units::clear);
            assertNotSame(units.getFirst(), units.getLast());

            final var a = units.getFirst().functions().getFirst();
            final var b = units.getLast().functions().getFirst();
            assertEquals(a.name(), b.name());
            assertNotSame(a, b);
            assertNotSame(a.body(), b.body());
            assertSame(project, graph.parent(units.getFirst()).orElseThrow());
            assertSame(units.getLast(), graph.parent(b).orElseThrow());
            assertSame(left, a.fragment().orElseThrow().source());
            assertSame(right, b.fragment().orElseThrow().source());
            assertEquals(new Position(1, 1, 0), a.fragment().orElseThrow().begin());
            assertEquals(new Position(2, 1, 2), b.fragment().orElseThrow().begin());

            final String json = GraphSerializer.serialize(graph);
            final var restored = GraphDeserializer.deserializeOrThrow(json);
            assertEquals(json, GraphSerializer.serialize(restored));
            final var restoredUnits = ((Project) restored.root()).translationUnits();
            assertEquals(List.of("left.cpp", "right.cpp"), restoredUnits.stream()
                .map(unit -> unit.fragment().orElseThrow().source().name()).toList());
            assertEquals(restoredUnits, restored.root().children(Identifiers.TRANSLATION_UNIT));
            assertEquals(new Position(2, 1, 2), restoredUnits.getLast().functions().getFirst()
                .fragment().orElseThrow().begin());
        }
    }

    @Test
    void overlappingProviderReadsAndReverseCompletionStillYieldInputOrder() throws Exception {
        final var firstEntered = new CountDownLatch(1);
        final var secondParsed = new CountDownLatch(1);
        final List<String> paths = List.of("first.cpp", "second.cpp", "third.cpp");
        final Map<String, String> files = Map.of(
            "first.cpp", "void a() {}",
            "second.cpp", "void b() {}",
            "third.cpp", "void c() {}");
        final SourceProvider reversed = path -> {
            switch (path) {
                case "first.cpp" -> {
                    firstEntered.countDown();
                    await(secondParsed);
                }
                case "second.cpp" -> await(firstEntered);
                case "third.cpp" -> {
                    // With exactly two workers and the first held, reaching the third
                    // provider call means the second unit has completed syntax.
                    secondParsed.countDown();
                }
                default -> throw new AssertionError(path);
            }
            return Optional.of(new StringSource(path, files.get(path)));
        };

        try (var parallel = new Parser(config(2).sourceProvider(reversed).build());
             var serial = new Parser(config(1).sourceProvider(SourceProvider.inMemory(files)).build())) {
            final var parallelGraph = parallel.parseProjectPaths(paths);
            final var serialGraph = serial.parseProjectPaths(paths);
            assertEquals(List.of("a", "b", "c"), ((Project) parallelGraph.root()).translationUnits().stream()
                .map(unit -> unit.functions().getFirst().name()).toList());
            assertEquals(GraphSerializer.serialize(serialGraph), GraphSerializer.serialize(parallelGraph));
        }
    }

    @Test
    void repeatedSnapshotsShareLexingButNotCursorsOrNodesAndNeverAcrossProjects() {
        final String code = "int same() { return 1; }";
        try (var parser = new Parser(config(2).build())) {
            final var first = (Project) parser.parseProject(List.of(
                new StringSource("same.cpp", code), new StringSource("same.cpp", code))).root();
            final var second = (Project) parser.parseProject(List.of(
                new StringSource("same.cpp", code), new StringSource("same.cpp", code))).root();
            final var a = first.translationUnits().getFirst();
            final var b = first.translationUnits().getLast();
            assertSame(a.fragment().orElseThrow().source(), b.fragment().orElseThrow().source());
            assertNotSame(a.fragment().orElseThrow().source(),
                second.translationUnits().getFirst().fragment().orElseThrow().source());
            assertNotSame(a, b);
            assertNotSame(a.functions().getFirst(), b.functions().getFirst());
            assertEquals("same", a.functions().getFirst().name());
            assertEquals("same", b.functions().getFirst().name());
        }
    }

    @Test
    void failedProjectsLeaveTheParserUsableAndEmptyProjectsRoundTrip() throws Exception {
        try (var parser = new Parser(config(2).build())) {
            final var error = assertThrows(IOException.class,
                () -> parser.parseProjectPaths(List.of("missing.cpp")));
            assertEquals("Source not found: missing.cpp", error.getMessage());
            final var invalid = new StringSource("bad.cpp", "void bad(");
            final var valid = new StringSource("good.cpp", "void good() {}");
            final var partial = (Project) parser.parseProject(List.of(valid, invalid)).root();
            assertEquals(2, partial.translationUnits().size());
            assertEquals("good", partial.translationUnits().getFirst().functions().getFirst().name());
            final var syntax = (ErrorDeclaration) partial.translationUnits().getLast().declarations().getFirst();
            assertSame(invalid, syntax.fragment().orElseThrow().source());
            assertSame(invalid, syntax.diagnosticFragment().orElseThrow().source());

            final var empty = parser.parseProject(List.of());
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(empty));
            assertTrue(((Project) restored.root()).translationUnits().isEmpty());
            assertEquals(1, ((Project) parser.parseProject(List.of(valid)).root()).translationUnits().size());
        }
    }

    private static void await(final CountDownLatch latch) throws IOException {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IOException("Project reads did not overlap");
            }
        } catch (final InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while coordinating project reads", failure);
        }
    }

    private static ParserConfiguration.Builder config(final int workers) {
        return ParserConfiguration.builder(Language.CPP03).maxWorkers(workers).syntaxOnly();
    }
}
