/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.FunctionTypeParameter;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;

class IndirectCallSignatureTest {
    @Test
    void importedMissingSlotsAmbiguousElementsAndCyclesNeverProveCallOrDiagnostic() {
        final var integer = new ComputedType(Kind.INT);
        final var function = ComputedType.function(1);
        final var slot = new FunctionTypeParameter(0);
        final var pointer = new ComputedType(Kind.POINTER);
        final var other = new ComputedType(Kind.POINTER);
        final var call = new ExpressionCall(null,new Variable(null,"p"),List.of(new IntegerLiteral(null,1)));
        final var root = new TranslationUnit(null,List.of());
        final var good = Graph.builder().setRoot(root).addEdge(pointer,function,Relation.TYPE_ELEMENT)
            .addEdge(function,integer,Relation.TYPE_RESULT).addEdge(function,slot,Relation.TYPE_PARAMETER)
            .addEdge(slot,integer,Relation.TYPE_ELEMENT).create();
        assertSame(integer,proof(good,call,pointer,integer).result());
        final var missing = Graph.builder().setRoot(root).addEdge(pointer,function,Relation.TYPE_ELEMENT)
            .addEdge(function,integer,Relation.TYPE_RESULT).create();
        final var ambiguous = Graph.builder().setRoot(root).addEdge(pointer,function,Relation.TYPE_ELEMENT)
            .addEdge(pointer,integer,Relation.TYPE_ELEMENT).addEdge(function,integer,Relation.TYPE_RESULT)
            .addEdge(function,slot,Relation.TYPE_PARAMETER).addEdge(slot,integer,Relation.TYPE_ELEMENT).create();
        final var cyclic = Graph.builder().setRoot(root).addEdge(pointer,function,Relation.TYPE_ELEMENT)
            .addEdge(function,integer,Relation.TYPE_RESULT).addEdge(function,slot,Relation.TYPE_PARAMETER)
            .addEdge(slot,other,Relation.TYPE_ELEMENT).addEdge(other,pointer,Relation.TYPE_ELEMENT).create();
        for (final var graph : List.of(missing,ambiguous,cyclic)) {
            final var proof = proof(graph,call,pointer,integer);
            assertNull(proof.result());
            assertNull(proof.error());
        }
    }

    private static IndirectCallSignature.Proof proof(final Graph graph, final ExpressionCall call,
                                                      final ComputedType type, final ComputedType actual) {
        return new IndirectCallSignature(graph, value -> AddressCompatibility.related(graph,value,Relation.TYPE_ELEMENT))
            .inspect(call,call.callee(),type,unused -> actual);
    }
}
