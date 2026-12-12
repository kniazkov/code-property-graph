/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import com.kniazkov.cpg.tree.Variable;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GraphTraversalTest {

    private static final Property<String> MARK_PROPERTY =
        new Property<>("test.traversal.mark", String.class);

    @Test
    void includesPureRootAndLeafAndEveryDetachedVertexOnce() {
        final var leaf = new Declarator(null, "unreferenced");
        final var root = new Declaration(null, "int", List.of(leaf));
        final var isolated = new Variable(null, "isolated");
        final var usage = new Variable(null, "x");
        final var target = new Declarator(null, "x");
        final var graph = Graph.builder().setRoot(root)
            .addProperty(isolated, MARK_PROPERTY, "kept")
            .addEdge(usage, target, Relation.REFERS_TO)
            .create();

        assertEquals(Set.of(root, leaf), graph.treeNodes());
        assertEquals(Set.of(root, leaf, isolated, usage, target), graph.nodes());
        assertTrue(graph.edges(target).isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> graph.treeNodes().clear());
        assertThrows(UnsupportedOperationException.class,
            () -> graph.incoming(target, Relation.REFERS_TO).clear());
    }

    @Test
    void filtersIncomingEdgesByTargetAndKindWithoutMutatingPriorSnapshots() {
        final var first = new Variable(null, "x");
        final var second = new Variable(null, "x");
        final var other = new Variable(null, "other");
        final var target = new Declarator(null, "x");
        final var root = new Addition(null, first, second);
        final var original = Graph.builder().setRoot(root)
            .addEdge(first, target, Relation.REFERS_TO)
            .addEdge(first, target, Relation.REFERS_TO)
            .addEdge(second, target, Relation.REFERS_TO)
            .addEdge(other, target, Relation.HAS_TYPE)
            .create();
        final var added = new Variable(null, "x");
        final var derived = original.edit().addEdge(added, target, Relation.REFERS_TO).create();

        assertEquals(Set.of(first, second), original.incoming(target, Relation.REFERS_TO));
        assertEquals(Set.of(other), original.incoming(target, Relation.HAS_TYPE));
        assertTrue(original.incoming(target, Relation.CALLS).isEmpty());
        assertTrue(original.incoming(first, Relation.REFERS_TO).isEmpty());
        assertEquals(Set.of(first, second, added), derived.incoming(target, Relation.REFERS_TO));
        assertFalse(original.nodes().contains(added));
        assertTrue(derived.nodes().contains(added));
    }

    @Test
    void enumeratesSemanticCyclesWithoutFollowingThemAsTreeLinks() {
        final var root = new Variable(null, "root");
        final var first = new Variable(null, "first");
        final var second = new Variable(null, "second");
        final var graph = Graph.builder().setRoot(root)
            .addEdge(first, second, Relation.CALLS)
            .addEdge(second, first, Relation.CALLS)
            .create();

        assertEquals(Set.of(root, first, second), graph.nodes());
        assertEquals(Set.of(root), graph.treeNodes());
        assertEquals(Set.of(second), graph.incoming(first, Relation.CALLS));
        assertEquals(Set.of(first), graph.incoming(second, Relation.CALLS));
        assertTrue(graph.parent(first).isEmpty());
    }

    @Test
    void retainsEqualButDistinctEndpointInstancesAndPassResults() {
        final var first = new EqualVariable("x");
        final var second = new EqualVariable("x");
        final var targetA = new EqualVariable("target");
        final var targetB = new EqualVariable("target");
        final var root = new Addition(null, first, second);
        final var graph = Graph.builder().setRoot(root)
            .addEdge(first, targetA, Relation.REFERS_TO)
            .addEdge(first, targetB, Relation.REFERS_TO)
            .addEdge(second, targetB, Relation.REFERS_TO)
            .addProperty(targetA, MARK_PROPERTY, "a")
            .addProperty(targetB, MARK_PROPERTY, "b")
            .create();

        assertEquals(first, second);
        assertEquals(5, graph.nodes().size());
        assertTrue(graph.nodes().contains(targetA));
        assertTrue(graph.nodes().contains(targetB));
        assertFalse(graph.nodes().contains(new EqualVariable("target")));
        assertEquals(2, graph.edges(first).size());
        assertSame(first, graph.incoming(targetA, Relation.REFERS_TO).iterator().next());
        final var sources = graph.incoming(targetB, Relation.REFERS_TO);
        assertEquals(2, sources.size());
        assertTrue(sources.contains(first));
        assertTrue(sources.contains(second));
        assertEquals(Optional.of("a"), graph.property(targetA, MARK_PROPERTY));
        assertEquals(Optional.of("b"), graph.property(targetB, MARK_PROPERTY));
    }

    @Test
    void keepsDescendantsOfDetachedComponentsWithoutWritingThemTwice() {
        final var root = new Variable(null, "x");
        final var child = new Declarator(null, "x");
        final var unreferenced = new Declarator(null, "y");
        final var detached = new Declaration(null, "int", List.of(child, unreferenced));
        final var graph = Graph.builder().setRoot(root)
            .addEdge(root, child, Relation.REFERS_TO)
            .addProperty(detached, MARK_PROPERTY, "component")
            .create();

        assertTrue(graph.nodes().contains(unreferenced));
        assertFalse(graph.treeNodes().contains(child));
        final var restored = GraphDeserializer.deserialize(GraphSerializer.serialize(graph)).orElseThrow();
        assertEquals(4, restored.nodes().size());
        final var restoredDetached = restored.nodes().stream().filter(Declaration.class::isInstance)
            .map(Declaration.class::cast).findFirst().orElseThrow();
        final var restoredChild = restoredDetached.declarators().getFirst();
        assertSame(restoredChild, restored.edges(restored.root()).iterator().next().node());
        assertEquals(Set.of(restored.root()), restored.incoming(restoredChild, Relation.REFERS_TO));
        assertTrue(restored.parent(restoredChild).isEmpty());
    }

    private record EqualVariable(String name) implements Expression {

        @Override
        public Type type() {
            return Variable.TYPE;
        }

        @Override
        public Optional<Fragment> fragment() {
            return Optional.empty();
        }

        @Override
        public Map<Property<?>, Object> properties() {
            return Map.of(Properties.NAME_PROPERTY, name);
        }

        @Override
        public List<Node> children(final String tag) {
            return Collections.emptyList();
        }
    }
}
