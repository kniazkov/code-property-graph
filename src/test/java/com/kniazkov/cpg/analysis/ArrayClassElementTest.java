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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;

class ArrayClassElementTest {
    @Test
    void exactCommittedQualifiedNestedArraysRespectUsePosition() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final Graph raw = parser.parse("struct S; const S bad[2][3]; struct S {}; const S after[2][3]; S* p[2]; extern S unknown[];");
            for (final var graph : List.of(raw, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(raw)))) {
                final var unit = (TranslationUnit) graph.root();
                final var before = object(unit, "bad");
                final var after = object(unit, "after");
                final var array = type(graph, before);
                assertSame(array, type(graph, after));
                final var leaf = ArrayClassElement.leaf(graph, array);
                assertNotNull(leaf);
                assertEquals(Kind.CLASS, leaf.kind());
                assertEquals(CvQualifiers.CONST, leaf.qualifiers());
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE, ClassNameIndex.completeness(graph, leaf, before));
                assertEquals(ClassNameIndex.Completeness.COMPLETE, ClassNameIndex.completeness(graph, leaf, after));
                assertNull(ArrayClassElement.leaf(graph, type(graph, object(unit, "p"))));
                assertNull(ArrayClassElement.leaf(graph, type(graph, object(unit, "unknown"))));
            }
        }
    }

    @Test
    void importedMissingAmbiguousCyclicAndUnqualifiedShapeFactsAreNotProof() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("struct S; const S array[2][3]; struct S {}; int tail;");
            final var unit = (TranslationUnit) graph.root();
            final var use = object(unit, "array");
            final var array = type(graph, use);
            final var leaf = ArrayClassElement.leaf(graph, array);
            assertNotNull(leaf);
            final var bound = new ComputedType(Kind.ARRAY, CvQualifiers.NONE, BigInteger.ONE);
            final var wrongBase = graph.edit().addEdge(array, bound, Relation.TYPE_UNQUALIFIED).create();
            final var twoElements = graph.edit().addEdge(array, leaf, Relation.TYPE_ELEMENT).create();
            final var cyclic = graph.edit().addEdge(bound, bound, Relation.TYPE_ELEMENT).create();
            final var missing = Graph.builder().setRoot(unit).addEdge(use, bound, Relation.HAS_TYPE).create();
            assertNull(ArrayClassElement.leaf(wrongBase, array));
            assertNull(ArrayClassElement.leaf(twoElements, array));
            assertNull(ArrayClassElement.leaf(cyclic, bound));
            assertNull(ArrayClassElement.leaf(missing, bound));
            final var plain = AddressCompatibility.related(graph, array, Relation.TYPE_UNQUALIFIED);
            final var plainElement = AddressCompatibility.related(graph, plain, Relation.TYPE_ELEMENT);
            final var duplicate = new ComputedType(Kind.ARRAY, CvQualifiers.NONE, plain.arrayBound().orElseThrow());
            final var falseBase = graph.edit().addEdge(plain, duplicate, Relation.TYPE_UNQUALIFIED)
                .addEdge(duplicate, plainElement, Relation.TYPE_ELEMENT).create();
            assertNull(ArrayClassElement.leaf(falseBase, plain));
            for (final var malformed : List.of(wrongBase, twoElements)) {
                final var imported = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(malformed));
                final var importedUse = object((TranslationUnit) imported.root(), "array");
                assertNull(ArrayClassElement.leaf(imported, type(imported, importedUse)));
            }
        }
    }

    private static Declarator object(final TranslationUnit unit, final String name) {
        return unit.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .flatMap(group -> group.declarators().stream()).filter(item -> item.name().equals(name)).findFirst().orElseThrow();
    }

    private static ComputedType type(final Graph graph, final Declarator declarator) {
        final var matches = graph.edges(declarator).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
        assertEquals(1, matches.size());
        return assertInstanceOf(ComputedType.class, matches.getFirst().node());
    }
}
