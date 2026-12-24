/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.CppIntegralType;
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

class CppCvQualifierIT extends CliTestSupport {

    @Test
    void packagedCliCanonicalizesCvTypeAndRecoversDuplicatedPointerQualifier() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/cv-qualifiers.cpp"), temp.resolve("cv.cpp"));
        final var result = run("--language", "cpp03", "cv.cpp", "--json", "cv.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("cv.json")));
        final var function = ((TranslationUnit) graph.root()).functions().getFirst();
        final var items = function.body().statements().stream().filter(Declaration.class::isInstance)
            .map(Declaration.class::cast).map(group -> group.declarators().getFirst()).toList();
        assertEquals(List.of("x", "v", "y"), items.stream().map(item -> item.name()).toList());
        final var x = type(graph, items.get(0), Relation.HAS_TYPE);
        final var v = type(graph, items.get(1), Relation.HAS_TYPE);
        final var y = type(graph, items.get(2), Relation.HAS_TYPE);
        assertSame(x, y);
        assertNotSame(x, v);
        assertEquals(CvQualifiers.CONST, x.qualifiers());
        assertEquals(CvQualifiers.VOLATILE, v.qualifiers());
        assertSame(type(graph, x, Relation.TYPE_UNQUALIFIED), type(graph, v, Relation.TYPE_UNQUALIFIED));
        assertEquals(CppIntegralType.layoutForNode(graph, items.get(0)), CppIntegralType.layoutForNode(graph, items.get(1)));

        Files.writeString(temp.resolve("bad.cpp"), "int *volatile volatile bad, *good;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var group = assertInstanceOf(Declaration.class, ((TranslationUnit) partial.root()).declarations().getFirst());
        final var error = assertInstanceOf(ErrorDeclarator.class, group.initDeclarators().getFirst());
        assertEquals("syntax.invalidTypeSpecifiers", error.code());
        assertEquals(List.of("*volatile volatile", "duplicateQualifier"), error.parameters());
        assertEquals(4, error.diagnosticFragment().orElseThrow().begin().offset());
        assertEquals(22, error.diagnosticFragment().orElseThrow().end().offset());
        assertEquals(1, DiagnosticCollector.collect(partial).size());
        assertTrue(partial.edges(error).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        final var good = type(partial, group.declarators().getFirst(), Relation.HAS_TYPE);
        assertEquals(CvQualifiers.NONE, good.qualifiers());
        assertEquals(ComputedType.Kind.INT, type(partial, good, Relation.TYPE_ELEMENT).kind());
    }

    private static ComputedType type(final Graph graph, final Node node, final Relation relation) {
        final var targets = graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
        assertEquals(1, targets.size());
        return assertInstanceOf(ComputedType.class, targets.getFirst());
    }
}
