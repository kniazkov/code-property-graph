/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.json.Json;
import com.kniazkov.json.JsonArray;
import com.kniazkov.json.JsonObject;
import java.util.List;
import org.junit.jupiter.api.Test;

class GraphSerializerTest {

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

    private static JsonObject parse(final String text) throws Exception {
        return Json.parse(text).objectValueOrThrow();
    }

    @Test
    void serializesNestedTreeEdgesAndProperties() throws Exception {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Graph graph = Graph.builder()
            .setRoot(declaration)
            .addEdge(declaration, declarator, Relation.DECLARES)
            .addProperty(declarator, "line", "10")
            .create();

        final JsonObject json = parse(GraphSerializer.serialize(graph));

        final JsonObject root = json.element("root").orElseThrow().objectValueOrThrow();
        assertEquals("declaration", root.element("type").orElseThrow().stringValueOrThrow());
        final int rootId = root.element("id").orElseThrow().intValueOrThrow();
        final JsonObject rootProperties =
            root.element("properties").orElseThrow().objectValueOrThrow();
        assertEquals(
            "int",
            rootProperties.element("type").orElseThrow().stringValueOrThrow()
        );

        final JsonObject children = root.element("children").orElseThrow().objectValueOrThrow();
        final JsonArray declarators =
            children.element("declarator").orElseThrow().arrayValueOrThrow();
        assertEquals(1, declarators.size());
        final JsonObject child = declarators.get(0).objectValueOrThrow();
        assertEquals("declarator", child.element("type").orElseThrow().stringValueOrThrow());
        final int childId = child.element("id").orElseThrow().intValueOrThrow();
        assertEquals(
            "x",
            child.element("properties").orElseThrow().objectValueOrThrow()
                .element("name").orElseThrow().stringValueOrThrow()
        );

        final JsonArray edges = json.element("edges").orElseThrow().arrayValueOrThrow();
        assertEquals(1, edges.size());
        final JsonObject edge = edges.get(0).objectValueOrThrow();
        assertEquals(rootId, edge.element("source").orElseThrow().intValueOrThrow());
        assertEquals(childId, edge.element("target").orElseThrow().intValueOrThrow());
        assertEquals(
            "DECLARES",
            edge.element("relation").orElseThrow().stringValueOrThrow()
        );

        final JsonObject properties =
            json.element("properties").orElseThrow().objectValueOrThrow();
        final JsonObject extra = properties.element(String.valueOf(childId))
            .orElseThrow().objectValueOrThrow();
        assertEquals("10", extra.element("line").orElseThrow().stringValueOrThrow());

        assertTrue(json.element("detached").isEmpty());
    }

    @Test
    void serializesDetachedReferencedNodes() throws Exception {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Variable usage = variable("x");
        final Graph graph = Graph.builder()
            .setRoot(declaration)
            .addEdge(declaration, declarator, Relation.DECLARES)
            .addEdge(usage, declarator, Relation.REFERS_TO)
            .create();

        final JsonObject json = parse(GraphSerializer.serialize(graph));

        final JsonArray detached = json.element("detached").orElseThrow().arrayValueOrThrow();
        assertEquals(1, detached.size());
        final JsonObject detachedNode = detached.get(0).objectValueOrThrow();
        assertEquals(
            "variable",
            detachedNode.element("type").orElseThrow().stringValueOrThrow()
        );
        final int usageId = detachedNode.element("id").orElseThrow().intValueOrThrow();

        final JsonArray edges = json.element("edges").orElseThrow().arrayValueOrThrow();
        boolean found = false;
        for (int index = 0; index < edges.size(); index++) {
            final JsonObject edge = edges.get(index).objectValueOrThrow();
            if ("REFERS_TO".equals(
                edge.element("relation").orElseThrow().stringValueOrThrow()
            )) {
                assertEquals(
                    usageId,
                    edge.element("source").orElseThrow().intValueOrThrow()
                );
                found = true;
            }
        }
        assertTrue(found);
    }

    @Test
    void serializesEmptyGraph() throws Exception {
        final Graph graph = Graph.builder().setRoot(declaration()).create();
        final JsonObject json = parse(GraphSerializer.serialize(graph));
        assertTrue(json.element("root").isPresent());
        assertTrue(json.element("edges").orElseThrow().arrayValueOrThrow().isEmpty());
        assertTrue(
            json.element("properties").orElseThrow().objectValueOrThrow().isEmpty()
        );
        assertTrue(json.element("detached").isEmpty());
    }

    @Test
    void indentationAffectsOutput() {
        final Graph graph = Graph.builder().setRoot(declaration()).create();
        final String two = GraphSerializer.serialize(graph, "  ");
        final String four = GraphSerializer.serialize(graph, "    ");
        assertTrue(two.contains("\n"));
        assertNotEquals(two, four);
    }
}
