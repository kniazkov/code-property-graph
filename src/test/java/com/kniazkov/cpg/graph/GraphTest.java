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

import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GraphTest {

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
            .addEdge(declaration, declarator, Relation.DECLARES)
            .addEdge(usage, new Edge(declarator, Relation.REFERS_TO))
            .addProperty(usage, "line", "10")
            .create();

        assertSame(declaration, graph.root());
        assertEquals(Set.of(new Edge(declarator, Relation.DECLARES)), graph.edges(declaration));
        assertEquals(Set.of(new Edge(declarator, Relation.REFERS_TO)), graph.edges(usage));
        assertEquals(Map.of("line", "10"), graph.properties(usage));
    }

    @Test
    void unknownNodesHaveEmptyViews() {
        final Declaration root = declaration(declarator("x"));
        final Graph graph = Graph.builder().setRoot(root).create();
        assertTrue(graph.edges(root).isEmpty());
        assertTrue(graph.properties(root).isEmpty());
    }

    @Test
    void nodesReturnsUnionOfKeys() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Variable usage = variable("x");
        final Graph graph = Graph.builder()
            .setRoot(declaration)
            .addEdge(declaration, declarator, Relation.DECLARES)
            .addProperty(usage, "line", "1")
            .create();
        assertEquals(Set.of(declaration, usage), graph.nodes());
    }

    @Test
    void edgesAreDeduplicated() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Graph graph = Graph.builder()
            .setRoot(declaration)
            .addEdge(declaration, declarator, Relation.DECLARES)
            .addEdge(declaration, declarator, Relation.DECLARES)
            .create();
        assertEquals(1, graph.edges(declaration).size());
    }

    @Test
    void viewsAreImmutable() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Graph graph = Graph.builder()
            .setRoot(declaration)
            .addEdge(declaration, declarator, Relation.DECLARES)
            .addProperty(declaration, "kind", "local")
            .create();
        assertThrows(UnsupportedOperationException.class, () -> graph.edges(declaration).clear());
        assertThrows(
            UnsupportedOperationException.class,
            () -> graph.properties(declaration).put("a", "b")
        );
        assertThrows(UnsupportedOperationException.class, () -> graph.nodes().clear());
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
        final Graph original = Graph.builder()
            .setRoot(declaration)
            .addEdge(declaration, declarator, Relation.DECLARES)
            .addProperty(usage, "line", "10")
            .create();

        final Graph derived = original.edit()
            .addEdge(usage, declarator, Relation.REFERS_TO)
            .addProperty(declaration, "kind", "local")
            .create();

        assertEquals(original.edges(declaration), derived.edges(declaration));
        assertEquals(original.properties(usage), derived.properties(usage));
        assertEquals(1, derived.edges(usage).size());
        assertEquals("local", derived.properties(declaration).get("kind"));
        // The original graph must not be affected.
        assertTrue(original.edges(usage).isEmpty());
        assertTrue(original.properties(declaration).isEmpty());
    }

    @Test
    void editingBuilderDoesNotAffectCreatedGraph() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Graph.Builder builder = Graph.builder()
            .setRoot(declaration)
            .addEdge(declaration, declarator, Relation.DECLARES);
        final Graph graph = builder.create();
        final Variable usage = variable("x");
        builder.addEdge(usage, declarator, Relation.REFERS_TO);
        assertTrue(graph.edges(usage).isEmpty());
    }
}
