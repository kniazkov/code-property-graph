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
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppIndependentDeclaratorTypesIT extends CliTestSupport {

    @Test
    void packagedCliPreservesCanonicalPointerChainAndRecoversMalformedPointerSlot() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/independent-pointer-declarators.cpp"), temp.resolve("types.cpp"));
        final var result = run("--language", "cpp03", "types.cpp", "--json", "types.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("types.json")));
        final var unit = (TranslationUnit) graph.root();
        final var group = assertInstanceOf(Declaration.class, unit.declarations().getFirst());
        final var items = group.declarators();
        assertEquals(List.of("a", "b", "c"), items.stream().map(node -> node.name()).toList());
        assertEquals(List.of(0, 1, 2), items.stream().map(node -> node.pointers().size()).toList());
        final var a = type(graph, items.get(0), Relation.HAS_TYPE);
        final var b = type(graph, items.get(1), Relation.HAS_TYPE);
        final var c = type(graph, items.get(2), Relation.HAS_TYPE);
        assertEquals(ComputedType.Kind.INT, a.kind());
        assertEquals(ComputedType.Kind.POINTER, b.kind());
        assertEquals(ComputedType.Kind.POINTER, c.kind());
        assertSame(a, type(graph, b, Relation.TYPE_ELEMENT));
        assertSame(b, type(graph, c, Relation.TYPE_ELEMENT));

        Files.writeString(temp.resolve("bad.cpp"), "int a, *, **c;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var damaged = assertInstanceOf(Declaration.class, ((TranslationUnit) partial.root()).declarations().getFirst());
        final var error = assertInstanceOf(ErrorDeclarator.class, damaged.initDeclarators().get(1));
        assertEquals("expectedToken", error.code());
        assertEquals(8, error.diagnosticFragment().orElseThrow().begin().offset());
        assertEquals(9, error.diagnosticFragment().orElseThrow().end().offset());
        assertEquals(1, DiagnosticCollector.collect(partial).size());
        assertTrue(partial.edges(error).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        assertSame(type(partial, damaged.declarators().getFirst(), Relation.HAS_TYPE),
            type(partial, type(partial, type(partial, damaged.declarators().getLast(), Relation.HAS_TYPE), Relation.TYPE_ELEMENT), Relation.TYPE_ELEMENT));
    }

    private static ComputedType type(final Graph graph, final Node node, final Relation relation) {
        final var targets = graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
        assertEquals(1, targets.size());
        return assertInstanceOf(ComputedType.class, targets.getFirst());
    }
}
