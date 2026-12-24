/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppArrayDeclaratorIT extends CliTestSupport {
    @Test
    void packagedParserPreservesArrayBoundAndRecoversAfterInvalidBound() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/array-suffix.cpp"), temp.resolve("array.cpp"));
        final var result = run("--language", "cpp03", "array.cpp", "--json", "array.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("array.json")));
        final var items = ((TranslationUnit) graph.root()).declarations().stream()
            .map(node -> assertInstanceOf(Declaration.class, node).declarators().getFirst()).toList();
        final var a = type(graph, items.get(0));
        final var b = type(graph, items.get(1));
        assertEquals(ComputedType.Kind.ARRAY, a.kind());
        assertEquals(BigInteger.valueOf(3), a.arrayBound().orElseThrow());
        assertEquals(ComputedType.Kind.ARRAY, b.kind());
        assertTrue(b.arrayBound().isEmpty());
        assertSame(a, type(graph, items.get(2)));
        Files.writeString(temp.resolve("bad.cpp"), "int a[0]; int b[2147483647+1]; int tail;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertEquals(List.of("bad.cpp:1:7: ERROR type.invalidArrayBound ZERO",
            "bad.cpp:1:17: ERROR type.invalidArrayBound OVERFLOW"), bad.error().strip().lines().toList());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        assertEquals(2, DiagnosticCollector.collect(partial).size());
        final var recovered = ((TranslationUnit) partial.root()).declarations();
        assertEquals("tail", assertInstanceOf(Declaration.class, recovered.getLast()).declarators().getFirst().name());
    }

    private static ComputedType type(final Graph graph, final Node node) {
        return assertInstanceOf(ComputedType.class, graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE)
            .findFirst().orElseThrow().node());
    }
}
