/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionTypeParameter;
import java.util.List;
import org.junit.jupiter.api.Test;

class AddressCompatibilityTest {
    @Test
    void duplicateImportedFunctionTypesAndIncompleteSignaturesAreNotMismatchEvidence() {
        final var root = new Function(null, "old", "int", List.of(), false, null);
        final var integer = new ComputedType(ComputedType.Kind.INT);
        final var different = new ComputedType(ComputedType.Kind.DOUBLE);
        final var a = ComputedType.function(1);
        final var b = ComputedType.function(1);
        final var c = ComputedType.function(1);
        final var incomplete = ComputedType.function(1);
        final var pa = new ComputedType(ComputedType.Kind.POINTER);
        final var pb = new ComputedType(ComputedType.Kind.POINTER);
        final var pc = new ComputedType(ComputedType.Kind.POINTER);
        final var pi = new ComputedType(ComputedType.Kind.POINTER);
        final var sa = new FunctionTypeParameter(0);
        final var sb = new FunctionTypeParameter(0);
        final var sc = new FunctionTypeParameter(0);
        final var graph = Graph.builder().setRoot(root)
            .addEdge(root, pa, Relation.HAS_TYPE)
            .addEdge(pa, a, Relation.TYPE_ELEMENT).addEdge(pb, b, Relation.TYPE_ELEMENT)
            .addEdge(pc, c, Relation.TYPE_ELEMENT).addEdge(pi, incomplete, Relation.TYPE_ELEMENT)
            .addEdge(a, integer, Relation.TYPE_RESULT).addEdge(b, integer, Relation.TYPE_RESULT)
            .addEdge(c, integer, Relation.TYPE_RESULT).addEdge(incomplete, integer, Relation.TYPE_RESULT)
            .addEdge(a, sa, Relation.TYPE_PARAMETER).addEdge(b, sb, Relation.TYPE_PARAMETER)
            .addEdge(c, sc, Relation.TYPE_PARAMETER)
            .addEdge(sa, integer, Relation.TYPE_ELEMENT).addEdge(sb, integer, Relation.TYPE_ELEMENT)
            .addEdge(sc, different, Relation.TYPE_ELEMENT).create();
        assertEquals(AddressCompatibility.Result.SAME, compare(graph, pa, pa));
        assertEquals(AddressCompatibility.Result.UNKNOWN, compare(graph, pa, pb));
        assertEquals(AddressCompatibility.Result.DIFFERENT_POINTEE, compare(graph, pa, pc));
        assertEquals(AddressCompatibility.Result.UNKNOWN, compare(graph, pa, pi));
        assertEquals(AddressCompatibility.Result.UNKNOWN, compare(graph, pi, pi));
    }

    private static AddressCompatibility.Result compare(final Graph graph, final ComputedType a, final ComputedType b) {
        return AddressCompatibility.compare(graph, a, b,
            type -> AddressCompatibility.related(graph,type,Relation.TYPE_ELEMENT),
            type -> AddressCompatibility.unqualified(graph,type));
    }
}
