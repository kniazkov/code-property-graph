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
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ClassSizeofProofTest {
    @Test
    void importedContradictoryLexicalAndCanonicalFactsCannotProveSizeof() throws Exception {
        final String source = "struct S; extern S s; extern S a[2]; struct U {}; struct S {}; int f(){sizeof(S); sizeof(s); sizeof(a); return 0;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse(source);
            for (final var graph : variants(parsed)) {
                final var sizes = sizes(graph);
                final var typeId = sizes.getFirst().typeId().orElseThrow();
                final var name = typeId.typeIdentifier().orElseThrow();
                final var variable = (Variable) ((Grouping) sizes.get(1).expression().orElseThrow()).expression();
                final var arrayUse = (Variable) ((Grouping) sizes.getLast().expression().orElseThrow()).expression();
                final var classes = ((TranslationUnit) graph.root()).classes();
                final var canonical = SizeofProof.nodeType(graph, classes.getFirst());
                final var other = SizeofProof.nodeType(graph, classes.get(1));
                final var arrayTarget = graph.edges(arrayUse).stream().filter(e -> e.relation() == Relation.REFERS_TO).findFirst().orElseThrow().node();
                final var array = SizeofProof.nodeType(graph, arrayTarget);
                for (final var size : sizes) assertKnown(graph, size);
                final var extraTypeTarget = graph.edit().addEdge(name, classes.get(1), Relation.REFERS_TO).create();
                final var extraVariableTarget = graph.edit().addEdge(variable, arrayTarget, Relation.REFERS_TO).create();
                final var extraAnchor = graph.edit().addEdge(canonical, classes.get(1), Relation.TYPE_DECLARATION).create();
                final var falseUnqualified = graph.edit().addEdge(canonical, other, Relation.TYPE_UNQUALIFIED).create();
                final var extraArrayElement = graph.edit().addEdge(array, other, Relation.TYPE_ELEMENT).create();
                final var cycle = new ComputedType(ComputedType.Kind.ARRAY, CvQualifiers.NONE, BigInteger.TWO);
                final var cyclicArray = graph.edit().addEdge(array, cycle, Relation.TYPE_ELEMENT)
                    .addEdge(cycle, cycle, Relation.TYPE_ELEMENT).create();
                for (final var malformed : variants(extraTypeTarget)) assertUnknown(malformed, sizes(malformed).getFirst());
                for (final var malformed : variants(extraVariableTarget)) assertUnknown(malformed, sizes(malformed).get(1));
                for (final var malformed : List.of(extraAnchor, falseUnqualified)) {
                    for (final var imported : variants(malformed)) {
                        for (final var size : sizes(imported)) assertUnknown(imported, size);
                    }
                }
                for (final var malformed : List.of(extraArrayElement, cyclicArray)) {
                    for (final var imported : variants(malformed)) assertUnknown(imported, sizes(imported).getLast());
                }
            }
        }
    }

    @Test
    void consistentButForeignTypeEdgesDoNotReplaceActualLexicalClassOrAlias() throws Exception {
        final String source = "struct S; extern S s; struct U {}; typedef S Alias; struct S {}; int f(){sizeof(S); sizeof(s); sizeof(Alias); return 0;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var sizes = sizes(graph);
            for (final var size : sizes) assertKnown(graph, size);
            final var foreign = SizeofProof.nodeType(graph, ((TranslationUnit) graph.root()).classes().get(1));
            final var typeId = sizes.getFirst().typeId().orElseThrow();
            final var classTarget = target(graph, typeId.typeIdentifier().orElseThrow());
            final var variable = (Variable) ((Grouping) sizes.get(1).expression().orElseThrow()).expression();
            final var aliasTypeId = sizes.getLast().typeId().orElseThrow();
            final var alias = target(graph, aliasTypeId.typeIdentifier().orElseThrow());
            // The replaced edges remain unique and mutually consistent.
            // Only the actual written declaration chain reveals the foreign class.
            final var wrongTypeId = replaceTypes(graph, Set.of(typeId, classTarget), foreign);
            final var wrongVariable = replaceTypes(graph, Set.of(variable, sizes.get(1).expression().orElseThrow(),
                target(graph, variable)), foreign);
            final var wrongAlias = replaceTypes(graph, Set.of(aliasTypeId, alias), foreign);
            for (final var imported : variants(wrongTypeId)) assertUnknown(imported, sizes(imported).getFirst());
            for (final var imported : variants(wrongVariable)) assertUnknown(imported, sizes(imported).get(1));
            for (final var imported : variants(wrongAlias)) assertUnknown(imported, sizes(imported).getLast());
        }
    }

    private static Node target(final Graph graph, final Node use) {
        return graph.edges(use).stream().filter(e -> e.relation() == Relation.REFERS_TO).findFirst().orElseThrow().node();
    }

    private static Graph replaceTypes(final Graph graph, final Set<Node> sources, final ComputedType foreign) {
        final var builder = Graph.builder().setRoot(graph.root());
        for (final Node node : graph.nodes()) {
            for (final var edge : graph.edges(node)) {
                if (sources.contains(node) && edge.relation() == Relation.HAS_TYPE) continue;
                builder.addEdge(node, edge);
            }
            graph.properties(node).forEach((key, value) -> {
                if (!node.properties().containsKey(key)) copyProperty(builder, node, key, value);
            });
        }
        for (final Node source : sources) builder.addEdge(source, foreign, Relation.HAS_TYPE);
        return builder.create();
    }

    private static <T> void copyProperty(final Graph.Builder builder, final Node node, final Property<T> key, final Object value) {
        builder.addProperty(node, key, key.valueType().cast(value));
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }

    private static List<Sizeof> sizes(final Graph graph) {
        return graph.treeNodes().stream().filter(Sizeof.class::isInstance).map(Sizeof.class::cast)
            .sorted(Comparator.comparingInt(n -> n.fragment().orElseThrow().begin().offset())).toList();
    }

    private static void assertKnown(final Graph graph, final Sizeof size) {
        final var proof = new SizeofProof(graph).inspect(size, node -> SizeofProof.nodeType(graph, node));
        assertEquals(CppIntegralType.UNSIGNED_LONG, proof.resultType());
        assertNull(proof.size());
        assertNull(proof.error());
    }

    private static void assertUnknown(final Graph graph, final Sizeof size) {
        final var proof = new SizeofProof(graph).inspect(size, node -> SizeofProof.nodeType(graph, node));
        assertNull(proof.resultType());
        assertNull(proof.size());
        assertNull(proof.error());
    }
}
