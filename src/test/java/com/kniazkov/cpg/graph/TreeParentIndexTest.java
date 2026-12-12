/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.algorithms.TreeCloner;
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
import org.junit.jupiter.api.Test;

class TreeParentIndexTest {

    @Test
    void findsStructuralParentsWithoutCreatingSemanticEdges() {
        final var inside = new Variable(null, "x");
        final var outside = new Variable(null, "x");
        final var nested = new Addition(null, inside, new Variable(null, "y"));
        final var root = new Addition(null, nested, new Variable(null, "z"));
        final Graph graph = Graph.builder().setRoot(root).create();

        assertSame(nested, graph.parent(inside).orElseThrow());
        assertSame(root, graph.parent(nested).orElseThrow());
        assertTrue(graph.parent(root).isEmpty());
        assertTrue(graph.parent(outside).isEmpty());
        assertTrue(graph.edges(inside).isEmpty());
        assertTrue(graph.edges(nested).isEmpty());
    }

    @Test
    void rejectsBothSameParentAndDifferentParentOccurrences() {
        final var shared = new Variable(null, "x");
        final var duplicate = new Addition(null, shared, shared);
        assertRejected(duplicate, "Repeated node", "root/left[0]", "root/right[0]");

        final var left = new Addition(null, shared, new Variable(null, "y"));
        final var right = new Addition(null, shared, new Variable(null, "z"));
        assertRejected(new Addition(null, left, right), "Repeated node",
            "root/left[0]/left[0]", "root/right[0]/left[0]");

        final var declarator = new Declarator(null, "item");
        assertRejected(new Declaration(null, "int", List.of(declarator, declarator)),
            "Repeated node", "root/declarator[0]", "root/declarator[1]");

        final Addition clone = (Addition) TreeCloner.clone(duplicate);
        final Graph graph = Graph.builder().setRoot(clone).create();
        assertNotSame(clone.left(), clone.right());
        assertSame(clone, graph.parent(clone.left()).orElseThrow());
        assertSame(clone, graph.parent(clone.right()).orElseThrow());
    }

    @Test
    void rejectsCyclesAndReportsTheAncestorAndBackLink() {
        final Expression cycle = new Expression() {
            @Override
            public Type type() {
                return Addition.TYPE;
            }

            @Override
            public Optional<Fragment> fragment() {
                return Optional.empty();
            }

            @Override
            public Map<Property<?>, Object> properties() {
                return Collections.emptyMap();
            }

            @Override
            public List<Node> children(final String tag) {
                if ("left".equals(tag)) {
                    return List.of(this);
                }
                return Collections.emptyList();
            }
        };
        final var root = new Addition(null, cycle, new Variable(null, "other"));
        assertRejected(root, "Cycle", "root/left[0]", "root/left[0]/left[0]");
    }

    @Test
    void matchesIdentityEvenWhenTwoOccurrencesCompareEqual() {
        final var first = new EqualVariable("x");
        final var second = new EqualVariable("x");
        final var nested = new Addition(null, second, new Variable(null, "y"));
        final var root = new Addition(null, first, nested);
        final Graph graph = Graph.builder().setRoot(root).create();

        assertSame(root, graph.parent(first).orElseThrow());
        assertSame(nested, graph.parent(second).orElseThrow());
        assertTrue(graph.parent(new EqualVariable("x")).isEmpty());
    }

    @Test
    void permitsSharedSemanticTargetsAndRebuildsTheIndexFromJson() {
        final var left = new Variable(null, "x");
        final var right = new Variable(null, "x");
        final var target = new Declarator(null, "x");
        final var root = new Addition(null, left, right);
        final Graph original = Graph.builder().setRoot(root)
            .addEdge(left, target, Relation.REFERS_TO)
            .addEdge(right, target, Relation.REFERS_TO)
            .create();

        final Graph restored = GraphDeserializer.deserialize(
            GraphSerializer.serialize(original)
        ).orElseThrow();
        final Addition restoredRoot = (Addition) restored.root();
        final Node restoredTarget = restored.edges(restoredRoot.left()).iterator().next().node();
        assertSame(restoredTarget, restored.edges(restoredRoot.right()).iterator().next().node());
        assertSame(restoredRoot, restored.parent(restoredRoot.left()).orElseThrow());
        assertSame(restoredRoot, restored.parent(restoredRoot.right()).orElseThrow());
        assertTrue(restored.parent(restoredTarget).isEmpty());
    }

    @Test
    void reindexesSharedSubtreesWithinEachGraphVersion() {
        final var shared = new Addition(null, new Variable(null, "a"), new Variable(null, "b"));
        final var oldChild = new Variable(null, "old");
        final var root = new Addition(null, shared, oldChild);
        final Graph original = Graph.builder().setRoot(root).create();
        final Node replacement = new Variable(null, "new");
        final Node newRoot = NodeReplacer.replace(root, Map.of(oldChild, replacement)).orElseThrow();
        final Graph derived = original.edit().setRoot(newRoot).create();

        assertSame(root, original.parent(shared).orElseThrow());
        assertSame(newRoot, derived.parent(shared).orElseThrow());
        assertSame(shared, derived.parent(shared.left()).orElseThrow());
        assertTrue(derived.parent(oldChild).isEmpty());
        assertSame(newRoot, derived.parent(replacement).orElseThrow());
    }

    private static void assertRejected(
        final Node root, final String problem, final String first, final String second
    ) {
        final var builder = Graph.builder().setRoot(root);
        final var error = assertThrows(IllegalArgumentException.class, builder::create);
        assertTrue(error.getMessage().contains(problem), error::getMessage);
        assertTrue(error.getMessage().contains(first + " and " + second)
            || error.getMessage().contains(second + " and " + first), error::getMessage);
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
