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
import org.junit.jupiter.api.Test;

class CppAbstractDeclaratorIT extends CliTestSupport {
    @Test
    void packagedGraphPreservesNamedAndUnnamedPointerToArrayParameters() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/abstract-declarator.cpp"), temp.resolve("abstract.cpp"));
        final var result = run("--language", "cpp03", "abstract.cpp", "--json", "abstract.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("abstract.json")));
        final var parameters = ((TranslationUnit) graph.root()).functions().getFirst().parameters();
        final var p = parameters.getFirst();
        final var unnamed = parameters.getLast();
        assertEquals("p", p.name().orElseThrow());
        assertTrue(unnamed.name().isEmpty());
        assertTrue(p.declarator().isPresent());
        assertTrue(unnamed.declarator().isPresent());
        assertEquals(1, graph.incoming(p, Relation.DECLARES).size());
        assertTrue(graph.incoming(unnamed, Relation.DECLARES).isEmpty());
        final var pointer = type(graph, p, Relation.HAS_TYPE);
        assertSame(pointer, type(graph, unnamed, Relation.HAS_TYPE));
        assertEquals(ComputedType.Kind.POINTER, pointer.kind());
        final var array = type(graph, pointer, Relation.TYPE_ELEMENT);
        assertEquals(ComputedType.Kind.ARRAY, array.kind());
        assertEquals(BigInteger.valueOf(3), array.arrayBound().orElseThrow());
        assertEquals(ComputedType.Kind.INT, type(graph, array, Relation.TYPE_ELEMENT).kind());
        Files.writeString(temp.resolve("bad.cpp"), "void f(int (*p)[3; int tail;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        final var recovered = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        assertEquals(1, DiagnosticCollector.collect(recovered).size());
        assertEquals("tail", assertInstanceOf(Declaration.class, ((TranslationUnit) recovered.root()).declarations().getLast())
            .declarators().getFirst().name());
    }

    private static ComputedType type(final Graph graph, final Node node, final Relation relation) {
        return assertInstanceOf(ComputedType.class, graph.edges(node).stream().filter(edge -> edge.relation() == relation)
            .findFirst().orElseThrow().node());
    }
}
