/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    void roundTripsStructuralChildrenAndProperties() {
        final Declarator declarator = declarator("x");
        final Declaration declaration = declaration(declarator);
        final Graph original = Graph.builder()
            .setRoot(declaration)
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
        assertEquals(Map.of(Properties.NAME_PROPERTY, "x", LINE_PROPERTY, 10),
            restored.properties(restoredDeclarator));
        assertSame(root, restored.parent(restoredDeclarator).orElseThrow());
        assertTrue(restored.edges(root).isEmpty());
    }

    @Test
    void roundTripsDistinctRelationKindsToTheSameDetachedTarget() {
        final Declarator target = declarator("x");
        final Variable usage = variable("x");
        // The extra kind exercises generic edge storage rather than semantic resolution.
        final Graph original = Graph.builder()
            .setRoot(usage)
            .addEdge(usage, target, Relation.REFERS_TO)
            .addEdge(usage, target, Relation.HAS_TYPE)
            .addEdge(usage, target, Relation.REFERS_TO)
            .create();

        final Graph restored = GraphDeserializer.deserialize(
            GraphSerializer.serialize(original)
        ).orElseThrow();

        final Variable root = assertInstanceOf(Variable.class, restored.root());
        final var edges = restored.edges(root);
        assertEquals("x", root.name());
        assertEquals(2, edges.size());
        final Declarator restoredTarget = assertInstanceOf(Declarator.class,
            edges.iterator().next().node());
        assertEquals("x", restoredTarget.name());
        assertEquals(Set.of(new Edge(restoredTarget, Relation.REFERS_TO),
            new Edge(restoredTarget, Relation.HAS_TYPE)), edges);
    }

    @Test
    void doesNotReadLegacyStructuralDeclaresAsAScopeEdge() {
        final String json = """
            {
              "root": {"id": 0, "type": "declaration", "properties": {"type": "int"},
                "children": {"declarator": [
                  {"id": 1, "type": "declarator", "properties": {"name": "x"}}
                ]}
              },
              "detached": [{"id": 2, "type": "variable", "properties": {"name": "x"}}],
              "edges": [
                {"source": 0, "target": 1, "relation": "DECLARES"},
                {"source": 2, "target": 1, "relation": "REFERS_TO"}
              ]
            }
            """;
        final Graph graph = GraphDeserializer.deserialize(json).orElseThrow();
        final Declaration root = assertInstanceOf(Declaration.class, graph.root());
        final Declarator child = root.declarators().getFirst();
        assertSame(root, graph.parent(child).orElseThrow());
        assertTrue(graph.edges(root).isEmpty());
        final Variable usage = graph.nodes().stream().filter(Variable.class::isInstance)
            .map(Variable.class::cast).findFirst().orElseThrow();
        assertEquals(Set.of(new Edge(child, Relation.REFERS_TO)), graph.edges(usage));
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
        final String integer = "{\"id\":1,\"type\":\"integer\",\"properties\":{\"value\":1}}";
        final String root = "{\"root\":{\"id\":0,\"type\":\"declaration\","
            + "\"properties\":{\"type\":\"int\"},\"children\":{";
        for (final String children : List.of("\"declarator\":[" + integer + "]",
            "\"declarator\":null", "\"undeclared\":[]")) {
            assertTrue(GraphDeserializer.deserialize(root + children + "}}}").isEmpty(), children);
        }
    }

    @Test
    void rejectsEmptyWrongTypeAndMultiElementRequiredChildSlots() {
        final String integer = "{\"id\":1,\"type\":\"integer\",\"properties\":{\"value\":1}}";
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
            + "\"type\":\"integer\",\"properties\":{\"value\":1},"
            + "\"children\":{}}]}}}";
        assertTrue(GraphDeserializer.deserialize(json).isEmpty());
    }

    @Test
    void rejectsUnknownAndRemovedRelationKinds() {
        final String json = "{\"root\":{\"id\":0,\"type\":\"declaration\","
            + "\"properties\":{\"type\":\"int\"},\"children\":{\"declarator\":["
            + "{\"id\":1,\"type\":\"declarator\",\"properties\":{\"name\":\"x\"},"
            + "\"children\":{}}]}},\"edges\":[{\"source\":0,\"target\":1,"
            + "\"relation\":\"%s\"}]}";
        for (final String relation : List.of("NOPE", "BODY", "CONDITION", "RETURNS", "INITIALIZES")) {
            assertTrue(GraphDeserializer.deserialize(json.formatted(relation)).isEmpty(), relation);
        }
    }
}
