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
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppPointerCvLayersIT extends CliTestSupport {

    @Test
    void packagedCliPreservesPointerVersusPointeeQualificationAndNestedRecovery() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/pointer-cv-layers.cpp"), temp.resolve("layers.cpp"));
        Files.writeString(temp.resolve("layers.cpp"), "int *const *volatile nested;\n", java.nio.file.StandardOpenOption.APPEND);
        final var result = run("--language", "cpp03", "layers.cpp", "--json", "layers.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("layers.json")));
        final var unit = (TranslationUnit) graph.root();
        final var p = type(graph, assertInstanceOf(Declaration.class, unit.declarations().get(0)).declarators().getFirst(), Relation.HAS_TYPE);
        final var q = type(graph, assertInstanceOf(Declaration.class, unit.declarations().get(1)).declarators().getFirst(), Relation.HAS_TYPE);
        final var nested = type(graph, assertInstanceOf(Declaration.class, unit.declarations().get(2)).declarators().getFirst(), Relation.HAS_TYPE);
        assertEquals(CvQualifiers.NONE, p.qualifiers());
        assertEquals(CvQualifiers.CONST, q.qualifiers());
        final var cp = type(graph, p, Relation.TYPE_ELEMENT);
        final var plain = type(graph, q, Relation.TYPE_ELEMENT);
        assertEquals(CvQualifiers.CONST, cp.qualifiers());
        assertEquals(CvQualifiers.NONE, plain.qualifiers());
        assertSame(plain, type(graph, cp, Relation.TYPE_UNQUALIFIED));
        assertEquals(CvQualifiers.VOLATILE, nested.qualifiers());
        assertSame(q, type(graph, nested, Relation.TYPE_ELEMENT));
        assertSame(q, type(graph, type(graph, nested, Relation.TYPE_UNQUALIFIED), Relation.TYPE_ELEMENT));

        Files.writeString(temp.resolve("bad.cpp"), "int *const *volatile volatile bad, *ok;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var group = assertInstanceOf(Declaration.class, ((TranslationUnit) partial.root()).declarations().getFirst());
        final var error = assertInstanceOf(ErrorDeclarator.class, group.initDeclarators().getFirst());
        assertEquals("syntax.invalidTypeSpecifiers", error.code());
        assertEquals(List.of("*volatile volatile", "duplicateQualifier"), error.parameters());
        assertEquals(11, error.diagnosticFragment().orElseThrow().begin().offset());
        assertEquals(29, error.diagnosticFragment().orElseThrow().end().offset());
        assertEquals(1, DiagnosticCollector.collect(partial).size());
        assertTrue(partial.edges(error).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        assertEquals(CvQualifiers.NONE, type(partial, group.declarators().getFirst(), Relation.HAS_TYPE).qualifiers());
    }

    private static ComputedType type(final Graph graph, final Node node, final Relation relation) {
        final var targets = graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
        assertEquals(1, targets.size());
        return assertInstanceOf(ComputedType.class, targets.getFirst());
    }
}
