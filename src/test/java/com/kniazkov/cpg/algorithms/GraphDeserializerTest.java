/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GraphDeserializerTest {

    private static final Property<Integer> LINE_PROPERTY = new Property<>("line", Integer.class);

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
    void roundTripsGraph() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Graph original = Graph.builder()
            .setRoot(declaration)
            .addEdge(declaration, declarator, Relation.DECLARES)
            .addProperty(declarator, LINE_PROPERTY, 10)
            .create();

        final Graph restored = GraphDeserializer.deserialize(
            GraphSerializer.serialize(original)
        ).orElseThrow();

        final Declaration root = assertInstanceOf(Declaration.class, restored.root());
        assertEquals("int", root.typeName());
        assertEquals(1, root.declarators().size());
        final Declarator restoredDeclarator = root.declarators().get(0);
        assertEquals("x", restoredDeclarator.name());
        assertEquals(Map.of(Declarator.NAME_PROPERTY, "x", LINE_PROPERTY, 10),
            restored.properties(restoredDeclarator));

        final var edges = restored.edges(root);
        assertEquals(1, edges.size());
        final Edge edge = edges.iterator().next();
        assertSame(restoredDeclarator, edge.node());
        assertEquals(Relation.DECLARES, edge.relation());
    }

    @Test
    void roundTripsDetachedNode() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Variable usage = variable("x");
        final Graph original = Graph.builder()
            .setRoot(declaration)
            .addEdge(declaration, declarator, Relation.DECLARES)
            .addEdge(usage, declarator, Relation.REFERS_TO)
            .create();

        final Graph restored = GraphDeserializer.deserialize(
            GraphSerializer.serialize(original)
        ).orElseThrow();

        final Declaration root = (Declaration) restored.root();
        final Declarator restoredDeclarator = root.declarators().get(0);

        Variable restoredUsage = null;
        for (final Node node : restored.nodes()) {
            if (node instanceof Variable candidate) {
                restoredUsage = candidate;
            }
        }
        assertNotNull(restoredUsage);
        assertEquals("x", restoredUsage.name());

        boolean found = false;
        for (final Edge edge : restored.edges(restoredUsage)) {
            if (edge.relation() == Relation.REFERS_TO) {
                assertSame(restoredDeclarator, edge.node());
                found = true;
            }
        }
        assertTrue(found);
    }

    @Test
    void roundTripsADeclarationWithAnEmptyList() {
        final Graph graph = Graph.builder().setRoot(declaration()).create();

        final String json = GraphSerializer.serialize(graph);
        assertFalse(json.contains("\"declarator\""));
        final var root = assertInstanceOf(Declaration.class,
            GraphDeserializer.deserialize(json).orElseThrow().root());
        assertEquals("int", root.typeName());
        assertEquals(List.of(), root.declarators());
    }

    @Test
    void acceptsAnOmittedChildrenObjectOrAnExplicitEmptyList() {
        final String root = "{\"root\":{\"id\":0,\"type\":\"declaration\","
            + "\"properties\":{\"type\":\"float\"}";
        for (final String children : List.of("", ",\"children\":{\"declarator\":[]}")) {
            final var restored = assertInstanceOf(Declaration.class,
                GraphDeserializer.deserialize(root + children + "}}").orElseThrow().root());
            assertEquals("float", restored.typeName());
            assertTrue(restored.declarators().isEmpty());
        }
    }

    @Test
    void preservesTheOrderOfANonEmptyList() {
        final var root = declaration(declarator("z"), declarator("a"), declarator("m"));
        final var json = GraphSerializer.serialize(Graph.builder().setRoot(root).create());
        final var restored = assertInstanceOf(Declaration.class,
            GraphDeserializer.deserialize(json).orElseThrow().root());
        assertEquals("int", restored.typeName());
        assertEquals(List.of("z", "a", "m"),
            restored.declarators().stream().map(Declarator::name).toList());
    }

    @Test
    void rejectsWrongListTypesAndUnknownTags() {
        final String integer = "{\"id\":1,\"type\":\"integer\",\"properties\":{\"value\":\"1\"}}";
        final String root = "{\"root\":{\"id\":0,\"type\":\"declaration\","
            + "\"properties\":{\"type\":\"int\"},\"children\":{";
        for (final String children : List.of("\"declarator\":[" + integer + "]",
            "\"declarator\":null", "\"undeclared\":[]")) {
            assertTrue(GraphDeserializer.deserialize(root + children + "}}}").isEmpty(), children);
        }
    }

    @Test
    void rejectsEmptyWrongTypeAndMultiElementRequiredChildSlots() {
        final String integer = "{\"id\":1,\"type\":\"integer\",\"properties\":{\"value\":\"1\"}}";
        final String declarator = "{\"id\":2,\"type\":\"declarator\",\"properties\":{\"name\":\"x\"}}";
        final String root = "{\"root\":{\"id\":0,\"type\":\"addition\","
            + "\"children\":{\"left\":[" + integer + "],\"right\":[";
        for (final String right : List.of("", declarator, integer + "," + integer)) {
            assertTrue(GraphDeserializer.deserialize(root + right + "]}}}").isEmpty(), right);
        }
    }

    @Test
    void returnsEmptyForInvalidJson() {
        assertTrue(GraphDeserializer.deserialize("not json").isEmpty());
    }

    @Test
    void returnsEmptyForUnknownType() {
        final String json = "{\"root\":{\"id\":0,\"type\":\"unknown\","
            + "\"properties\":{},\"children\":{}}}";
        assertTrue(GraphDeserializer.deserialize(json).isEmpty());
    }

    @Test
    void returnsEmptyWhenNodeIsIncomplete() {
        // An addition with only the left operand cannot be built.
        final String json = "{\"root\":{\"id\":0,\"type\":\"addition\","
            + "\"properties\":{},\"children\":{\"left\":[{\"id\":1,"
            + "\"type\":\"integer\",\"properties\":{\"value\":\"1\"},"
            + "\"children\":{}}]}}}";
        assertTrue(GraphDeserializer.deserialize(json).isEmpty());
    }

    @Test
    void returnsEmptyForUnknownRelation() {
        final String json = "{\"root\":{\"id\":0,\"type\":\"declaration\","
            + "\"properties\":{\"type\":\"int\"},\"children\":{\"declarator\":["
            + "{\"id\":1,\"type\":\"declarator\",\"properties\":{\"name\":\"x\"},"
            + "\"children\":{}}]}},\"edges\":[{\"source\":0,\"target\":1,"
            + "\"relation\":\"NOPE\"}]}";
        assertTrue(GraphDeserializer.deserialize(json).isEmpty());
    }
}
