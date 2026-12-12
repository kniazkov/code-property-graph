/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class GraphTreeReplacerTest {

    private static final Property<String> RESULT_PROPERTY =
        new Property<>("test.revision.result", String.class);
    // Stand-in for a pass diagnostic; the dedicated diagnostic model is not implemented yet.
    private static final Property<String> DIAGNOSTIC_PROPERTY =
        new Property<>("test.revision.diagnostic", String.class);

    @Test
    void reusesUnchangedNodesButDropsAllDerivedDataAndRebuildsParents() {
        final var fragment = new StringSource("test.cpp", "a + b + c").fragment(0, 9);
        final var a = new Variable(null, "a");
        final var b = new Variable(null, "b");
        final var c = new Variable(null, "c");
        final var sibling = new Addition(null, b, c);
        final var root = new Addition(fragment, a, sibling);
        final var detached = new Declarator(null, "a");
        final var input = Graph.builder().setRoot(root)
            .addEdge(a, detached, Relation.REFERS_TO)
            .addEdge(b, a, Relation.HAS_TYPE)
            .addEdge(c, b, Relation.HAS_TYPE)
            .addEdge(detached, root, Relation.HAS_TYPE)
            .addProperty(a, DIAGNOSTIC_PROPERTY, "stale diagnostic")
            .addProperty(b, RESULT_PROPERTY, "may depend on edited tree")
            .addProperty(root, RESULT_PROPERTY, "old ancestor")
            .addProperty(detached, RESULT_PROPERTY, "old detached")
            .create();

        final var replacement = new IntegerLiteral(null, 7);
        final var edited = GraphTreeReplacer.replace(input, Map.of(a, replacement)).orElseThrow();
        final var editedRoot = assertInstanceOf(Addition.class, edited.root());

        assertNotSame(root, editedRoot);
        assertSame(sibling, editedRoot.right());
        assertSame(replacement, editedRoot.left());
        assertSame(fragment, editedRoot.fragment().orElseThrow());
        assertSame(editedRoot, edited.parent(sibling).orElseThrow());
        assertSame(sibling, edited.parent(b).orElseThrow());
        assertSame(editedRoot, edited.parent(replacement).orElseThrow());
        assertEquals(Set.of(editedRoot, replacement, sibling, b, c), edited.nodes());
        assertEquals(edited.treeNodes(), edited.nodes());
        assertTrue(edited.incoming(a, Relation.HAS_TYPE).isEmpty());
        assertTrue(edited.incoming(b, Relation.HAS_TYPE).isEmpty());
        assertTrue(edited.edges(a).isEmpty());
        assertTrue(edited.edges(b).isEmpty());
        assertTrue(edited.edges(detached).isEmpty());
        assertTrue(edited.property(a, DIAGNOSTIC_PROPERTY).isEmpty());
        assertTrue(edited.property(b, RESULT_PROPERTY).isEmpty());
        assertTrue(edited.property(editedRoot, RESULT_PROPERTY).isEmpty());
        assertEquals(Optional.of("b"), edited.property(b, Properties.NAME_PROPERTY));
        assertEquals(Optional.of(7), edited.property(replacement, Properties.VALUE_PROPERTY));

        assertSame(root, input.root());
        assertSame(root, input.parent(sibling).orElseThrow());
        assertEquals(Set.of(b), input.incoming(a, Relation.HAS_TYPE));
        assertEquals(Set.of(a), input.incoming(detached, Relation.REFERS_TO));
        assertEquals(Optional.of("stale diagnostic"), input.property(a, DIAGNOSTIC_PROPERTY));
        assertEquals(Optional.of("old ancestor"), input.property(root, RESULT_PROPERTY));
    }

    @Test
    void rejectsWrongChildTypeAndRepeatedOccurrenceWithoutChangingInput() {
        final var old = new Variable(null, "old");
        final var sibling = new Variable(null, "sibling");
        final var root = new Addition(null, old, sibling);
        final var input = Graph.builder().setRoot(root)
            .addProperty(old, DIAGNOSTIC_PROPERTY, "existing").create();

        assertTrue(GraphTreeReplacer.replace(input, Map.of(old, new Declarator(null, "a"))).isEmpty());
        assertTrue(GraphTreeReplacer.replace(input, Map.of(old, sibling)).isEmpty());
        assertSame(root, input.root());
        assertSame(root, input.parent(old).orElseThrow());
        assertEquals(Optional.of("existing"), input.property(old, DIAGNOSTIC_PROPERTY));
    }

    @Test
    void noStructuralChangeReturnsTheOriginalSnapshot() {
        final var node = new Variable(null, "x");
        final var input = Graph.builder().setRoot(node)
            .addProperty(node, RESULT_PROPERTY, "keep").create();

        assertSame(input, GraphTreeReplacer.replace(input, Map.of()).orElseThrow());
        assertSame(input, GraphTreeReplacer.replace(input, Map.of(node, node)).orElseThrow());
        assertSame(input, GraphTreeReplacer.replace(input,
            Map.of(new Variable(null, "x"), new Variable(null, "unused"))).orElseThrow());
    }

    @Test
    void replacementAndFreshAnalysisSurviveJsonRoundTrip() throws Exception {
        final var old = new Variable(null, "old");
        final var sibling = new Variable(null, "keep");
        final var root = new Addition(null, old, sibling);
        final var target = new Declarator(null, "old");
        final var input = Graph.builder().setRoot(root)
            .addEdge(old, target, Relation.REFERS_TO)
            .addProperty(old, DIAGNOSTIC_PROPERTY, "obsolete")
            .create();
        final var replacement = new Variable(null, "new");
        final var edited = GraphTreeReplacer.replace(input, Map.of(old, replacement)).orElseThrow();

        final var replacementTarget = new Declarator(null, "new");
        final Graph recomputed;
        try (var workers = Executors.newSingleThreadExecutor()) {
            recomputed = GraphPassGroup.run(edited, List.of((graph, writer) -> {
                writer.addEdge(replacement, replacementTarget, Relation.REFERS_TO);
                writer.addProperty(replacement, RESULT_PROPERTY, "updated");
            }), workers);
        }

        final Graph restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(recomputed));
        final Addition restoredRoot = assertInstanceOf(Addition.class, restored.root());
        final Variable restoredChild = assertInstanceOf(Variable.class, restoredRoot.left());
        final Node restoredTarget = restored.edges(restoredChild).iterator().next().node();
        assertEquals("new", restoredChild.name());
        assertEquals("new", assertInstanceOf(Declarator.class, restoredTarget).name());
        assertSame(restoredRoot, restored.parent(restoredChild).orElseThrow());
        assertEquals(4, restored.nodes().size());
        assertEquals(Set.of(restoredChild), restored.incoming(restoredTarget, Relation.REFERS_TO));
        assertEquals(Optional.of("updated"), restored.property(restoredChild, RESULT_PROPERTY));
        assertTrue(restored.nodes().stream().allMatch(
            node -> restored.property(node, DIAGNOSTIC_PROPERTY).isEmpty()
        ));
    }
}
