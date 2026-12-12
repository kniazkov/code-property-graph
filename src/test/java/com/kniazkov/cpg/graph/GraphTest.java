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

import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import com.kniazkov.cpg.tree.Variable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class GraphTest {

    private static final Property<Integer> LINE_PROPERTY = new Property<>("line", Integer.class);
    private static final Property<String> KIND_PROPERTY = new Property<>("kind", String.class);
    private static final Property<Boolean> FLAG_PROPERTY = new Property<>("test.flag", Boolean.class);

    private static Declarator declarator(final String name) {
        return (Declarator) new Declarator.DeclaratorBuilder().setName(name).create();
    }

    private static Declaration declaration(final Declarator... declarators) {
        return (Declaration) new Declaration.DeclarationBuilder()
            .setTypeName("int")
            .setDeclarators(List.of(declarators))
            .create();
    }

    private static Variable variable(final String name) {
        return (Variable) new Variable.VariableBuilder().setName(name).create();
    }

    @Test
    void builderStoresRootEdgesAndProperties() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Variable usage = variable("x");

        final Graph graph = Graph.builder()
            .setRoot(declaration)
            .addEdge(usage, new Edge(declarator, Relation.REFERS_TO))
            .addProperty(usage, LINE_PROPERTY, 10)
            .create();

        assertSame(declaration, graph.root());
        assertSame(declaration, graph.parent(declarator).orElseThrow());
        assertTrue(graph.edges(declaration).isEmpty());
        assertEquals(Set.of(new Edge(declarator, Relation.REFERS_TO)), graph.edges(usage));
        assertEquals(Map.of(Properties.NAME_PROPERTY, "x", LINE_PROPERTY, 10),
            graph.properties(usage));
    }

    @Test
    void queriesWithNoGraphDataStillReturnOwnProperties() {
        final Declaration root = declaration(declarator("x"));
        final Graph graph = Graph.builder().setRoot(root).create();
        assertTrue(graph.edges(root).isEmpty());
        assertEquals(Map.of(Properties.TYPE_NAME_PROPERTY, "int"), graph.properties(root));
        assertTrue(graph.property(root, LINE_PROPERTY).isEmpty());
    }

    @Test
    void nodesReturnsUnionOfKeys() {
        final Declarator target = declarator("x");
        final Variable usage = variable("x");
        final Graph graph = Graph.builder()
            .setRoot(usage)
            .addEdge(usage, target, Relation.REFERS_TO)
            .addProperty(target, LINE_PROPERTY, 1)
            .create();
        assertEquals(Set.of(usage, target), graph.nodes());
    }

    @Test
    void edgesDeduplicateExactMatchesButKeepDistinctRelationKinds() {
        final Variable source = variable("x");
        final Declarator target = declarator("x");
        // Use the same endpoints to verify that storage distinguishes relation kinds.
        final Graph graph = Graph.builder()
            .setRoot(source)
            .addEdge(source, target, Relation.REFERS_TO)
            .addEdge(source, target, Relation.HAS_TYPE)
            .addEdge(source, target, Relation.REFERS_TO)
            .create();
        assertEquals(Set.of(new Edge(target, Relation.REFERS_TO),
            new Edge(target, Relation.HAS_TYPE)), graph.edges(source));
    }

    @Test
    void viewsAreImmutable() {
        final Declarator target = declarator("x");
        final Variable usage = variable("x");
        final Graph graph = Graph.builder()
            .setRoot(usage)
            .addEdge(usage, target, Relation.REFERS_TO)
            .addProperty(usage, KIND_PROPERTY, "local")
            .create();
        assertThrows(UnsupportedOperationException.class, () -> graph.edges(usage).clear());
        assertThrows(
            UnsupportedOperationException.class,
            () -> graph.properties(usage).put(KIND_PROPERTY, "b")
        );
        assertThrows(UnsupportedOperationException.class, () -> graph.nodes().clear());
    }

    @Test
    void preferredOrderChangesIterationButNotGraphMembership() {
        final Declarator target = declarator("x");
        final Variable root = variable("x");
        final Variable unrelated = variable("x");
        final Graph graph = Graph.builder().setRoot(root)
            .addEdge(root, target, Relation.REFERS_TO)
            .create(List.of(unrelated, target, target));

        assertEquals(List.of(target, root), List.copyOf(graph.nodes()));
        assertFalse(graph.nodes().contains(unrelated));
        assertEquals(Set.of(root), graph.treeNodes());
    }

    @Test
    void createRequiresRoot() {
        final Graph.Builder builder = Graph.builder();
        assertFalse(builder.valid());
        assertThrows(IllegalStateException.class, builder::create);
    }

    @Test
    void editCopiesData() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Variable usage = variable("x");
        final Variable anotherUsage = variable("x");
        final Graph original = Graph.builder()
            .setRoot(declaration)
            .addEdge(anotherUsage, declarator, Relation.REFERS_TO)
            .addProperty(usage, LINE_PROPERTY, 10)
            .create();

        final Graph derived = original.edit()
            .addEdge(usage, declarator, Relation.REFERS_TO)
            .addProperty(declaration, KIND_PROPERTY, "local")
            .create();

        assertEquals(original.edges(anotherUsage), derived.edges(anotherUsage));
        assertEquals(original.properties(usage), derived.properties(usage));
        assertEquals(1, derived.edges(usage).size());
        assertEquals(Optional.of("local"), derived.property(declaration, KIND_PROPERTY));
        // The original graph must not be affected.
        assertTrue(original.edges(usage).isEmpty());
        assertTrue(original.property(declaration, KIND_PROPERTY).isEmpty());
    }

    @Test
    void editingBuilderDoesNotAffectCreatedGraph() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Graph.Builder builder = Graph.builder().setRoot(declaration);
        final Graph graph = builder.create();
        final Variable usage = variable("x");
        builder.addEdge(usage, declarator, Relation.REFERS_TO).addProperty(usage, FLAG_PROPERTY, false);
        assertTrue(graph.edges(usage).isEmpty());
        assertTrue(graph.property(usage, FLAG_PROPERTY).isEmpty());
        assertEquals(Optional.of(false), builder.create().property(usage, FLAG_PROPERTY));
    }

    @Test
    void oneKeyCanBeOwnOrDerivedDependingOnTheNodeType() {
        final var own = variable("");
        final var derived = new IntegerLiteral(null, 0);
        final var root = new Addition(null, own, derived);
        final Graph graph = Graph.builder().setRoot(root)
            .addProperty(derived, Properties.NAME_PROPERTY, "computed")
            .addProperty(derived, FLAG_PROPERTY, false)
            .create();

        assertEquals(Optional.of(""), graph.property(own, Properties.NAME_PROPERTY));
        assertEquals(Optional.of("computed"), graph.property(derived, Properties.NAME_PROPERTY));
        assertEquals(Optional.of(0), graph.property(derived, Properties.VALUE_PROPERTY));
        assertEquals(Optional.of(false), graph.property(derived, FLAG_PROPERTY));
        assertTrue(graph.property(own, FLAG_PROPERTY).isEmpty());
        assertEquals(Map.of(Properties.VALUE_PROPERTY, 0,
            Properties.NAME_PROPERTY, "computed", FLAG_PROPERTY, false), graph.properties(derived));
    }

    @Test
    void rejectsAnOwnKeyEvenWhenItsValueIsMissing() {
        final Node node = new Node() {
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
                return Map.of();
            }

            @Override
            public List<Node> children(final String tag) {
                return List.of();
            }
        };
        final Graph.Builder builder = Graph.builder().setRoot(node);
        assertTrue(node.property(Properties.NAME_PROPERTY).isEmpty());
        assertThrows(IllegalArgumentException.class,
            () -> builder.addProperty(node, Properties.NAME_PROPERTY, "computed"));
        assertTrue(builder.create().properties(node).isEmpty());
    }

    @Test
    void rejectsMutableValuesBeforePublication() {
        final var root = variable("x");
        final var mutable = new ArrayList<String>();
        final var key = new Property<>("test.mutable", Object.class);
        final Graph.Builder builder = Graph.builder().setRoot(root);
        assertThrows(IllegalArgumentException.class, () -> builder.addProperty(root, key, mutable));
        assertTrue(builder.create().property(root, key).isEmpty());
    }

    @Test
    void disallowsConflictingValuesWithoutReplacingTheWinner() {
        final var root = variable("x");
        final Graph.Builder builder = Graph.builder().setRoot(root);
        builder.addProperty(root, FLAG_PROPERTY, false);
        builder.addProperty(root, FLAG_PROPERTY, false);
        assertThrows(IllegalStateException.class, () -> builder.addProperty(root, FLAG_PROPERTY, true));

        final Graph original = builder.create();
        final Graph.Builder editing = original.edit();
        assertThrows(IllegalStateException.class, () -> editing.addProperty(root, FLAG_PROPERTY, true));
        editing.addProperty(root, LINE_PROPERTY, 20);
        assertEquals(Optional.of(false), original.property(root, FLAG_PROPERTY));
        assertTrue(original.property(root, LINE_PROPERTY).isEmpty());
        assertEquals(Optional.of(20), editing.create().property(root, LINE_PROPERTY));
    }

    @Test
    void concurrentWritesAreIdempotentOrConflictAtomically() throws Exception {
        assertConcurrentWriters(1, 1);
        assertConcurrentWriters(1, 2);
        assertConcurrentWriters(2, 1);
    }

    private static void assertConcurrentWriters(final int first, final int second) throws Exception {
        final var root = variable("x");
        final Graph.Builder builder = Graph.builder().setRoot(root);
        final var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            final var a = pool.submit(() -> tryWrite(builder, root, start, first));
            final var b = pool.submit(() -> tryWrite(builder, root, start, second));
            final boolean firstWon = a.get(5, TimeUnit.SECONDS);
            final boolean secondWon = b.get(5, TimeUnit.SECONDS);
            if (first == second) {
                assertTrue(firstWon && secondWon);
            } else {
                assertTrue(firstWon != secondWon);
            }
            assertEquals(Optional.of(firstWon ? first : second), builder.create()
                .property(root, LINE_PROPERTY));
        }
    }

    private static boolean tryWrite(
        final Graph.Builder builder, final Node node, final CyclicBarrier start, final int value
    ) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            builder.addProperty(node, LINE_PROPERTY, value);
            return true;
        } catch (final IllegalStateException conflict) {
            assertTrue(conflict.getMessage().contains(LINE_PROPERTY.name()));
            return false;
        }
    }
}
