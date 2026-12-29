/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class CvTypePoolTest {

    @Test
    void qualifiersMergeIdempotentlyWithoutChangingAnyRepresentationIdentity() {
        final var pool = new TypePool();
        final var intType = pool.builtin(ComputedType.Kind.INT, CppTargetDataModel.LP64);
        final var constType = pool.qualify(intType, CvQualifiers.CONST).type();
        final var volatileType = pool.qualify(intType, CvQualifiers.VOLATILE).type();
        final var both = pool.qualify(intType, CvQualifiers.CONST_VOLATILE);
        assertSame(both.type(), pool.qualify(constType, CvQualifiers.VOLATILE).type());
        assertSame(both.type(), pool.qualify(volatileType, CvQualifiers.CONST).type());
        assertSame(constType, pool.qualify(constType, CvQualifiers.CONST).type());
        assertSame(constType, pool.qualify(constType, CvQualifiers.NONE).type());
        assertSame(intType, both.unqualified());
        assertNotSame(intType, constType);
        assertNotSame(constType, volatileType);
        assertSame(constType, pool.qualify(pool.builtin(ComputedType.Kind.INT, CppTargetDataModel.ILP32), CvQualifiers.CONST).type());
        final var lpLong = pool.builtin(ComputedType.Kind.LONG, CppTargetDataModel.LP64);
        final var ilLong = pool.builtin(ComputedType.Kind.LONG, CppTargetDataModel.ILP32);
        assertNotSame(pool.qualify(lpLong, CvQualifiers.CONST).type(), pool.qualify(ilLong, CvQualifiers.CONST).type());

        for (final var kind : ComputedType.Kind.values()) {
            if (kind == ComputedType.Kind.POINTER || kind == ComputedType.Kind.CLASS || kind == ComputedType.Kind.REFERENCE || kind == ComputedType.Kind.ARRAY
                || kind == ComputedType.Kind.FUNCTION) {
                continue;
            }
            final var base = pool.builtin(kind, CppTargetDataModel.LP64);
            for (final var set : CvQualifiers.values()) {
                final var qualified = pool.qualify(base, set);
                assertEquals(kind, qualified.type().kind());
                assertEquals(set, qualified.type().qualifiers());
                assertSame(base, qualified.unqualified());
                assertSame(qualified.type(), pool.qualify(qualified.type(), set).type());
            }
        }

        final var pointer = pool.pointer(constType, CppTargetDataModel.LP64);
        final var qualifiedPointer = pool.qualify(pointer, CvQualifiers.CONST_VOLATILE);
        assertSame(pointer, qualifiedPointer.unqualified());
        assertSame(constType, qualifiedPointer.related());
        assertNotSame(pool.pointer(intType, CppTargetDataModel.LP64), pointer);
        assertNotSame(qualifiedPointer.type(), pool.qualify(pool.pointer(constType, CppTargetDataModel.ILP32),
            CvQualifiers.CONST_VOLATILE).type());

        // References are not builtin or directly cv-qualified object types. Qualifying
        // their referred-to object changes its identity, not the reference's own cv set.
        final var reference = pool.reference(constType);
        assertEquals(CvQualifiers.NONE, reference.qualifiers());
        assertSame(reference, pool.reference(constType));
        assertNotSame(reference, pool.reference(intType));
        assertSame(reference, pool.qualify(reference, CvQualifiers.NONE).type());
        assertSame(constType, pool.qualify(reference, CvQualifiers.NONE).related());
        assertThrows(IllegalArgumentException.class, () -> pool.qualify(reference, CvQualifiers.CONST));
        assertThrows(IllegalArgumentException.class, () -> pool.reference(reference));
        assertThrows(IllegalArgumentException.class, () -> pool.reference(pool.builtin(ComputedType.Kind.VOID, CppTargetDataModel.LP64)));
        // Function identity is composed, not a builtin. Direct cv function
        // qualification has no representation in the supported fixed profile.
        final var callable = pool.function(intType, java.util.List.of(intType, intType));
        assertSame(callable, pool.function(intType, java.util.List.of(intType, intType)));
        assertEquals(ComputedType.Kind.FUNCTION, callable.type().kind());
        assertEquals(CvQualifiers.NONE, callable.type().qualifiers());
        assertThrows(IllegalArgumentException.class, () -> pool.builtin(ComputedType.Kind.FUNCTION, CppTargetDataModel.LP64));
        assertThrows(IllegalArgumentException.class, () -> pool.qualify(callable.type(), CvQualifiers.CONST));
    }

    @Test
    void arrayBoundAndElementIdentityRemainExactWithoutOwnCvQualification() {
        final var pool = new TypePool();
        final var base = pool.builtin(ComputedType.Kind.INT, CppTargetDataModel.LP64);
        final var bound = java.math.BigInteger.valueOf(3);
        final var array = pool.array(base, bound);
        assertSame(array, pool.array(base, java.math.BigInteger.valueOf(3)));
        assertNotSame(array, pool.array(base, null));
        assertNotSame(array, pool.array(base, java.math.BigInteger.TWO));
        assertNotSame(array, pool.array(pool.qualify(base, CvQualifiers.CONST).type(), bound));
        assertThrows(IllegalArgumentException.class, () -> pool.array(base, java.math.BigInteger.ZERO));
        assertThrows(IllegalArgumentException.class, () -> pool.array(pool.array(base, null), bound));
        assertThrows(IllegalArgumentException.class, () -> pool.qualify(array, CvQualifiers.CONST));
        assertThrows(IllegalArgumentException.class, () -> new ComputedType(ComputedType.Kind.INT, CvQualifiers.NONE, bound));
        final var builder = ComputedType.TYPE.builder();
        assertTrue(builder.setProperty(com.kniazkov.cpg.tree.Properties.TYPE_KIND, "ARRAY"));
        assertTrue(builder.setProperty(com.kniazkov.cpg.tree.Properties.ARRAY_BOUND, bound));
        assertTrue(builder.valid());
        assertEquals(bound, assertInstanceOf(ComputedType.class, builder.create()).arrayBound().orElseThrow());
    }

    @Test
    void standaloneExpressionSeedingUsesUnqualifiedCounterpartNotQualifiedBuiltin() throws Exception {
        try (var parser = new Parser(Language.CPP03);
             var workers = Executors.newSingleThreadExecutor()) {
            final var graph = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(
                parser.parse("int f(){ const int x=1; return x; }")));
            final var function = ((TranslationUnit) graph.root()).functions().getFirst();
            final var x = ((Declaration) function.body().statements().getFirst()).declarators().getFirst();
            final var literal = x.initializer().orElseThrow();
            final var use = ((Return) function.body().statements().getLast()).expression().orElseThrow();
            final var qualified = type(graph, x, Relation.HAS_TYPE);
            final var base = type(graph, qualified, Relation.TYPE_UNQUALIFIED);
            assertEquals(CvQualifiers.NONE, base.qualifiers());
            assertEquals(CvQualifiers.CONST, qualified.qualifiers());
            final var recomputed = GraphPassGroup.run(graph, List.of(new ExpressionTypePass()), workers);
            assertSame(base, type(recomputed, literal, Relation.HAS_TYPE));
            assertSame(qualified, type(recomputed, use, Relation.HAS_TYPE));
        }
    }

    private static ComputedType type(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, edges.size());
        return assertInstanceOf(ComputedType.class, edges.getFirst().node());
    }
}
