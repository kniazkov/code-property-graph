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
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppGroupedDeclaratorIT extends CliTestSupport {
    @Test
    void packagedCliPreservesGroupedPhysicalRangesAndSharedTypeIdentity() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/grouped.cpp"), temp.resolve("grouped.cpp"));
        final var result = run("--language", "cpp03", "grouped.cpp", "--json", "grouped.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("grouped.json")));
        final var nodes = ((TranslationUnit) graph.root()).declarations();
        final var p = assertInstanceOf(Declaration.class, nodes.get(0)).declarators().getFirst();
        final var q = assertInstanceOf(Declaration.class, nodes.get(1)).declarators().getFirst();
        final var r = assertInstanceOf(Declaration.class, nodes.get(2)).declarators().getFirst();
        assertEquals(5, p.group().orElseThrow().fragment().orElseThrow().begin().offset());
        assertEquals(8, p.group().orElseThrow().fragment().orElseThrow().end().offset());
        assertEquals(14, q.group().orElseThrow().fragment().orElseThrow().begin().offset());
        assertEquals(18, q.group().orElseThrow().fragment().orElseThrow().end().offset());
        assertSame(p, graph.parent(p.pointers().getFirst()).orElseThrow());
        assertSame(q.group().orElseThrow(), graph.parent(q.pointers().getFirst()).orElseThrow());
        final var type = type(graph, p, Relation.HAS_TYPE);
        assertSame(type, type(graph, q, Relation.HAS_TYPE));
        assertSame(type, type(graph, type(graph, r, Relation.HAS_TYPE), Relation.TYPE_ELEMENT));
        assertEquals(ComputedType.Kind.INT, type(graph, type, Relation.TYPE_ELEMENT).kind());
        Files.writeString(temp.resolve("bad.cpp"), "int ((*bad; int tail;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertEquals("bad.cpp:1:11: ERROR expectedToken RIGHT_PAREN, SEMICOLON", bad.error().strip());
        final var recovery = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var declarations = ((TranslationUnit) recovery.root()).declarations();
        final var error = assertInstanceOf(ErrorDeclaration.class, declarations.getFirst());
        assertEquals(10, error.diagnosticFragment().orElseThrow().begin().offset());
        assertEquals(11, error.diagnosticFragment().orElseThrow().end().offset());
        assertEquals(1, DiagnosticCollector.collect(recovery).size());
        assertEquals("tail", assertInstanceOf(Declaration.class, declarations.getLast()).declarators().getFirst().name());
    }

    private static ComputedType type(final Graph graph, final Node anchor, final Relation relation) {
        return assertInstanceOf(ComputedType.class, graph.edges(anchor).stream().filter(edge -> edge.relation() == relation)
            .findFirst().orElseThrow().node());
    }
}
