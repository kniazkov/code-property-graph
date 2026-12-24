/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;

class CppArrayCvIT extends CliTestSupport {
    @Test
    void packagedGraphPreservesEffectiveArrayCvAndCanonicalUnqualifiedCounterpart() throws Exception {
        Files.writeString(temp.resolve("cv.cpp"), "extern const int a[2]; extern int b[2]; extern const int (*p)[2]; ");
        final var result = run("--language", "cpp03", "cv.cpp", "--json", "cv.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("cv.json")));
        final var declarations = ((TranslationUnit) graph.root()).declarations().stream()
            .map(node -> assertInstanceOf(Declaration.class, node).declarators().getFirst()).toList();
        final var a = type(graph, declarations.get(0), Relation.HAS_TYPE);
        final var b = type(graph, declarations.get(1), Relation.HAS_TYPE);
        final var p = type(graph, declarations.get(2), Relation.HAS_TYPE);
        assertEquals(ComputedType.Kind.ARRAY, a.kind());
        assertEquals(CvQualifiers.NONE, a.qualifiers());
        assertEquals(CvQualifiers.CONST, graph.effectiveCvQualifiers(a).orElseThrow());
        assertEquals(BigInteger.TWO, a.arrayBound().orElseThrow());
        assertSame(b, type(graph, a, Relation.TYPE_UNQUALIFIED));
        assertEquals(CvQualifiers.NONE, graph.effectiveCvQualifiers(b).orElseThrow());
        assertEquals(CvQualifiers.CONST, type(graph, a, Relation.TYPE_ELEMENT).qualifiers());
        assertSame(a, type(graph, p, Relation.TYPE_ELEMENT));
        assertEquals(CvQualifiers.NONE, graph.effectiveCvQualifiers(p).orElseThrow());
    }

    private static ComputedType type(final Graph graph, final Node node, final Relation relation) {
        return assertInstanceOf(ComputedType.class, graph.edges(node).stream().filter(edge -> edge.relation() == relation)
            .findFirst().orElseThrow().node());
    }
}
