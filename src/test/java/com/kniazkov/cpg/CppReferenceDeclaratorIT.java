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
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ReferenceSpecifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppReferenceDeclaratorIT extends CliTestSupport {
    @Test
    void packagedReferenceTypesAndInvalidCombinationsPreserveOperatorsAndRanges() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/reference-prefix.cpp"), temp.resolve("reference.cpp"));
        final var result = run("--language", "cpp03", "reference.cpp", "--json", "reference.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("reference.json")));
        final var nodes = ((TranslationUnit) graph.root()).declarations();
        final var x = assertInstanceOf(Declaration.class, nodes.get(0)).declarators().getFirst();
        final var r = assertInstanceOf(Declaration.class, nodes.get(1)).declarators().getFirst();
        final var p = assertInstanceOf(Declaration.class, nodes.get(2)).declarators().getFirst();
        final var s = assertInstanceOf(Declaration.class, nodes.get(3)).declarators().getFirst();
        assertEquals("r", r.name());
        assertEquals("s", s.name());
        final var ref = assertInstanceOf(ReferenceSpecifier.class, r.operators().getFirst());
        assertSame(r, graph.parent(ref).orElseThrow());
        assertSame(s.group().orElseThrow(), graph.parent(s.operators().getLast()).orElseThrow());
        assertEquals(ComputedType.Kind.REFERENCE, type(graph, r, Relation.HAS_TYPE).kind());
        assertEquals(CvQualifiers.NONE, type(graph, r, Relation.HAS_TYPE).qualifiers());
        assertSame(type(graph, x, Relation.HAS_TYPE), type(graph, type(graph, r, Relation.HAS_TYPE), Relation.TYPE_ELEMENT));
        assertSame(type(graph, p, Relation.HAS_TYPE), type(graph, type(graph, s, Relation.HAS_TYPE), Relation.TYPE_ELEMENT));
        Files.writeString(temp.resolve("bad.cpp"), "void& bad; int &*other; int tail;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertEquals(List.of("bad.cpp:1:5: ERROR type.invalidReferenceDeclarator REFERENCE_TO_VOID",
            "bad.cpp:1:17: ERROR type.invalidReferenceDeclarator POINTER_TO_REFERENCE"), bad.error().strip().lines().toList());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var recovered = ((TranslationUnit) partial.root()).declarations();
        assertEquals(3, recovered.size());
        for (int index = 0; index < 2; index++) {
            final var invalid = assertInstanceOf(Declaration.class, recovered.get(index)).declarators().getFirst();
            assertFalse(invalid.operators().isEmpty());
            assertTrue(partial.edges(invalid).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        }
        assertEquals(2, DiagnosticCollector.collect(partial).size());
        assertEquals("tail", assertInstanceOf(Declaration.class, recovered.getLast()).declarators().getFirst().name());
    }

    private static ComputedType type(final Graph graph, final Node node, final Relation relation) {
        return assertInstanceOf(ComputedType.class, graph.edges(node).stream().filter(edge -> edge.relation() == relation)
            .findFirst().orElseThrow().node());
    }
}
