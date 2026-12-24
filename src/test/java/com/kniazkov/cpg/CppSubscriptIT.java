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
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppSubscriptIT extends CliTestSupport {
    @Test
    void packagedGraphRetainsBothArrayDimensionsAndConsumerLocalConversions() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/subscript.cpp"), temp.resolve("index.cpp"));
        final var result = run("--language", "cpp03", "index.cpp", "--json", "index.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("index.json")));
        final var unit = (TranslationUnit) graph.root();
        final var array = type(graph, assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst(), Relation.HAS_TYPE);
        final var outer = assertInstanceOf(Subscript.class,
            assertInstanceOf(Return.class, unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
        final var inner = assertInstanceOf(Subscript.class, outer.left());
        assertEquals(ComputedType.Kind.ARRAY, array.kind());
        assertEquals(BigInteger.TWO, array.arrayBound().orElseThrow());
        final var row = type(graph, inner, Relation.HAS_TYPE);
        assertSame(type(graph, array, Relation.TYPE_ELEMENT), row);
        assertEquals(BigInteger.valueOf(3), row.arrayBound().orElseThrow());
        assertEquals(ComputedType.Kind.INT, type(graph, outer, Relation.HAS_TYPE).kind());
        assertSame(array, type(graph, inner.left(), Relation.HAS_TYPE));
        final var innerDecay = edge(graph, inner, Relation.HAS_CONVERSION);
        final var outerDecay = edge(graph, outer, Relation.HAS_CONVERSION);
        assertSame(inner.left(), edge(graph, innerDecay, Relation.CONVERSION_SOURCE));
        assertSame(inner, edge(graph, outerDecay, Relation.CONVERSION_SOURCE));
        assertSame(row, type(graph, type(graph, innerDecay, Relation.HAS_TYPE), Relation.TYPE_ELEMENT));
        assertSame(type(graph, outer, Relation.HAS_TYPE), type(graph, type(graph, outerDecay, Relation.HAS_TYPE), Relation.TYPE_ELEMENT));
        Files.writeString(temp.resolve("bad.cpp"), "int a[2]; int f(){ a[1.0]; return a[0]; }");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertEquals(List.of("bad.cpp:1:22: ERROR type.invalidSubscript NON_INTEGRAL_INDEX, ARRAY, DOUBLE"), bad.error().strip().lines().toList());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        assertEquals(1, DiagnosticCollector.collect(partial).size());
        final var recovered = assertInstanceOf(Subscript.class,
            assertInstanceOf(Return.class, ((TranslationUnit) partial.root()).functions().getFirst().body().statements().getLast())
                .expression().orElseThrow());
        assertEquals(ComputedType.Kind.INT, type(partial, recovered, Relation.HAS_TYPE).kind());
    }

    private static Node edge(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, edges.size());
        return edges.getFirst().node();
    }
    private static ComputedType type(final Graph graph, final Node node, final Relation relation) {
        return assertInstanceOf(ComputedType.class, edge(graph, node, relation));
    }
}
