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
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppSizeofIT extends CliTestSupport {
    @Test
    void packagedSizeofKeepsTargetValuesWithoutExecutedOperandEdges() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/sizeof.cpp"), temp.resolve("sizeof.cpp"));
        final var result = run("--language", "cpp03", "sizeof.cpp", "--json", "sizeof.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("sizeof.json")));
        final var f = ((TranslationUnit) graph.root()).functions().getFirst();
        final var sum = assertInstanceOf(Addition.class,
            assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
        final var left = assertInstanceOf(Sizeof.class, sum.left());
        final var right = assertInstanceOf(Sizeof.class, sum.right());
        assertTrue(left.typeId().isPresent());
        assertTrue(right.expression().isPresent());
        assertEquals(ComputedType.Kind.UNSIGNED_LONG, type(graph, left).kind());
        assertEquals(BigInteger.valueOf(8), graph.property(left, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
        assertEquals(BigInteger.valueOf(4), graph.property(right, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
        assertEquals(BigInteger.valueOf(12), graph.property(sum, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
        final var increment = assertInstanceOf(PreIncrement.class, assertInstanceOf(Grouping.class, right.expression().orElseThrow()).expression());
        assertTrue(graph.incoming(increment, Relation.CFG_EVALUATES).isEmpty());
        assertTrue(graph.incoming(increment, Relation.DFG_WRITE).isEmpty());
        assertTrue(graph.incoming(increment.operand(), Relation.DFG_READ).isEmpty());
        Files.writeString(temp.resolve("bad.cpp"), "int f(){ return sizeof(void); } int tail;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertEquals(List.of("bad.cpp:1:24: ERROR type.invalidSizeof VOID"), bad.error().strip().lines().toList());
        final var recovered = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        assertEquals(1, DiagnosticCollector.collect(recovered).size());
    }

    private static ComputedType type(final Graph graph, final Node node) {
        return assertInstanceOf(ComputedType.class, graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE)
            .findFirst().orElseThrow().node());
    }
}
