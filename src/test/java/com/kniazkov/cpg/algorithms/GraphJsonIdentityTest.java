/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GraphJsonIdentityTest {

    private static final Property<String> MARK_PROPERTY =
        new Property<>("test.json.identity.mark", String.class);

    @Test
    void preservesSharedTargetsAndDistinctSameNamedInstancesWithOwnPassResults() {
        final var first = new Variable(null, "x");
        final var second = new Variable(null, "x");
        final var third = new Variable(null, "x");
        final var pair = new Addition(null, second, third);
        final var root = new Addition(null, first, pair);
        final var shared = new Declarator(null, "x");
        final var other = new Declarator(null, "x");
        final var bare = new Declarator(null, "bare");
        final var graph = Graph.builder().setRoot(root)
            .addEdge(first, shared, Relation.REFERS_TO)
            .addEdge(second, shared, Relation.REFERS_TO)
            .addEdge(third, other, Relation.REFERS_TO)
            .addEdge(third, bare, Relation.HAS_TYPE)
            .addProperty(first, MARK_PROPERTY, "first")
            .addProperty(second, MARK_PROPERTY, "second")
            .addProperty(shared, MARK_PROPERTY, "shared")
            .addProperty(other, MARK_PROPERTY, "other")
            .create();

        final var restored = roundTrip(graph);
        final var restoredRoot = assertInstanceOf(Addition.class, restored.root());
        final var restoredFirst = restoredRoot.left();
        final var restoredPair = assertInstanceOf(Addition.class, restoredRoot.right());
        final var restoredSecond = restoredPair.left();
        final var restoredThird = restoredPair.right();
        final var restoredShared = target(restored, restoredFirst, Relation.REFERS_TO);
        final var restoredOther = target(restored, restoredThird, Relation.REFERS_TO);
        final var restoredBare = target(restored, restoredThird, Relation.HAS_TYPE);

        assertSame(restoredShared, target(restored, restoredSecond, Relation.REFERS_TO));
        assertNotSame(restoredShared, restoredOther);
        assertEquals(restoredShared.properties(), restoredOther.properties());
        assertNotSame(restoredFirst, restoredSecond);
        assertSame(restoredRoot, restored.parent(restoredFirst).orElseThrow());
        assertSame(restoredPair, restored.parent(restoredSecond).orElseThrow());
        assertTrue(restored.parent(restoredRoot).isEmpty());
        assertTrue(restored.parent(restoredShared).isEmpty());
        assertEquals(Set.of(restoredFirst, restoredSecond),
            restored.incoming(restoredShared, Relation.REFERS_TO));
        assertEquals(Set.of(restoredThird), restored.incoming(restoredOther, Relation.REFERS_TO));
        assertEquals(Optional.of("first"), restored.property(restoredFirst, MARK_PROPERTY));
        assertEquals(Optional.of("second"), restored.property(restoredSecond, MARK_PROPERTY));
        assertEquals(Optional.of("shared"), restored.property(restoredShared, MARK_PROPERTY));
        assertEquals(Optional.of("other"), restored.property(restoredOther, MARK_PROPERTY));
        assertEquals(Set.of(restoredThird), restored.incoming(restoredBare, Relation.HAS_TYPE));
        assertTrue(restored.edges(restoredBare).isEmpty());
        assertTrue(restored.property(restoredBare, MARK_PROPERTY).isEmpty());
        assertTrue(restored.nodes().contains(restoredBare));
        assertEquals(5, restored.treeNodes().size());
        assertEquals(8, restored.nodes().size());
    }

    @Test
    void roundTripsASemanticCycleWithoutCreatingStructuralParents() {
        final var root = new Variable(null, "root");
        final var a = new Variable(null, "a");
        final var b = new Variable(null, "b");
        final var graph = Graph.builder().setRoot(root)
            .addEdge(root, a, Relation.CALLS)
            .addEdge(a, b, Relation.CALLS)
            .addEdge(b, a, Relation.CALLS)
            .create();

        final var restored = roundTrip(graph);
        final var restoredA = target(restored, restored.root(), Relation.CALLS);
        final var restoredB = target(restored, restoredA, Relation.CALLS);

        assertSame(restoredA, target(restored, restoredB, Relation.CALLS));
        assertEquals(Set.of(restored.root(), restoredB), restored.incoming(restoredA, Relation.CALLS));
        assertTrue(restored.parent(restoredA).isEmpty());
        assertTrue(restored.parent(restoredB).isEmpty());
        assertEquals(3, restored.nodes().size());
    }

    @Test
    void rejectsUnknownEndpointAndPropertyIds() {
        final String root = "{\"root\":" + variable(0, "x");
        assertInvalid(root + ",\"edges\":[{\"source\":0,\"target\":9,\"relation\":\"REFERS_TO\"}]}",
            "unknown node id: 9");
        assertInvalid(root + ",\"edges\":[{\"source\":8,\"target\":0,\"relation\":\"REFERS_TO\"}]}",
            "unknown node id: 8");
        assertInvalid(root + ",\"properties\":{\"7\":{}}}", "unknown node id: 7");
    }

    @Test
    void rejectsRepeatedStructuralDefinitionsEvenWhenIdentical() {
        final String root = """
            {"root":{"id":0,"type":"addition","children":{"left":[%s],"right":[%s]}}}
            """;
        final String left = variable(1, "x");
        assertInvalid(root.formatted(left, left), "duplicate node definition for id: 1");
        assertInvalid(root.formatted(left, variable(1, "other")), "duplicate node definition for id: 1");
        assertInvalid(root.formatted(variable(0, "ancestor"), variable(1, "y")),
            "duplicate node definition for id: 0");
    }

    @Test
    void rejectsIdReuseBetweenRootAndDetachedDefinitionsOrWithinDetachedDefinitions() {
        final String root = "{\"root\":" + variable(0, "x") + ",\"detached\":[";
        assertInvalid(root + variable(0, "other") + "]}", "duplicate node definition for id: 0");
        assertInvalid(root + variable(2, "one") + "," + variable(2, "two") + "]}",
            "duplicate node definition for id: 2");
    }

    @Test
    void writerRejectsOneStructuralInstanceInBothRootAndDetachedTrees() {
        final var child = new Declarator(null, "x");
        final var root = new Declaration(null, "int", List.of(child));
        final var detached = new Declaration(null, "long", List.of(child));
        final var graph = Graph.builder().setRoot(root)
            .addProperty(detached, MARK_PROPERTY, "retained").create();

        final var error = assertThrows(IllegalArgumentException.class,
            () -> GraphSerializer.serialize(graph));
        assertTrue(error.getMessage().contains("repeated structural node instance"));
    }

    private static Graph roundTrip(final Graph graph) {
        return GraphDeserializer.deserialize(GraphSerializer.serialize(graph)).orElseThrow();
    }

    private static Node target(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation)
            .findFirst().orElseThrow().node();
    }

    private static String variable(final int id, final String name) {
        return """
            {"id":%d,"type":"variable","properties":{"name":"%s"}}
            """.formatted(id, name);
    }

    private static void assertInvalid(final String json, final String diagnostic) {
        final var error = assertThrows(IllegalArgumentException.class,
            () -> GraphDeserializer.deserializeOrThrow(json));
        assertEquals(diagnostic, error.getMessage());
        assertTrue(GraphDeserializer.deserialize(json).isEmpty());
    }
}
