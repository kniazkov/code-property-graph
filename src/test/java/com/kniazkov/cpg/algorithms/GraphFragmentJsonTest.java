/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MetadataSource;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.json.Json;
import com.kniazkov.json.JsonException;
import com.kniazkov.json.JsonObject;
import org.junit.jupiter.api.Test;

class GraphFragmentJsonTest {

    @Test
    void writesOneSourceNameAndNoTextForASingleSourceTree() {
        final String text = "/* private comment 😀 */\r\n1 + 2\n#else\nprivate_branch";
        final var source = new StringSource("src/Main.cpp", text);
        final var left = new IntegerLiteral(source.fragment(text.indexOf('1'), text.indexOf('1') + 1), 1);
        final var right = new IntegerLiteral(source.fragment(text.indexOf('2'), text.indexOf('2') + 1), 2);
        final var root = new Addition(source.fragment(0, text.length()), left, right);
        final String json = GraphSerializer.serialize(Graph.builder().setRoot(root).create());

        assertEquals(2, json.split("src/Main.cpp", -1).length);
        assertFalse(json.contains("private comment"));
        assertFalse(json.contains("private_branch"));
        assertFalse(json.contains("1 + 2"));

        final var restored = (Addition) restore(json).root();
        final Fragment restoredRoot = assertRestored(root, restored);
        assertSame(restoredRoot.source(), assertRestored(left, restored.left()).source());
        assertSame(restoredRoot.source(), assertRestored(right, restored.right()).source());
    }

    @Test
    void scopesInheritanceAcrossMissingFragmentsFileSwitchesAndUnnamedSources()
        throws JsonException {
        final var main = new StringSource("src/Main.cpp", "1 + 2 + 3 + 4 + 5");
        final var header = new StringSource("include/Value.hpp", "2 + 3");
        final var unnamed = new StringSource("3");
        final var point = new IntegerLiteral(main.fragment(0, 0), 1);
        final var headerValue = new IntegerLiteral(header.fragment(0, 1), 2);
        final var unnamedValue = new IntegerLiteral(unnamed.fragment(0, 1), 3);
        final var headerBranch = new Addition(header.fragment(0, 5), headerValue, unnamedValue);
        final var noFragment = new Addition(null, point, headerBranch);
        final var right = new IntegerLiteral(main.fragment(16, 17), 5);
        final var root = new Addition(main.fragment(0, 17), noFragment, right);
        final String json = GraphSerializer.serialize(Graph.builder().setRoot(root).create());

        final JsonObject rootObject = object(Json.parse(json).objectValueOrThrow(), "root");
        final JsonObject missingObject = child(rootObject, "left");
        assertTrue(missingObject.element("fragment").isEmpty());
        final JsonObject pointObject = object(child(missingObject, "left"), "fragment");
        assertEquals(object(pointObject, "begin"), object(pointObject, "end"));
        assertTrue(pointObject.element("source").isEmpty());
        final JsonObject headerObject = child(missingObject, "right");
        assertEquals("include/Value.hpp", sourceName(headerObject));
        assertEquals("", sourceName(child(headerObject, "right")));
        assertTrue(object(child(rootObject, "right"), "fragment").element("source").isEmpty());

        final var restored = (Addition) restore(json).root();
        final Fragment restoredRoot = assertRestored(root, restored);
        final var restoredMissing = (Addition) restored.left();
        assertTrue(restoredMissing.fragment().isEmpty());
        assertSame(restoredRoot.source(), assertRestored(point, restoredMissing.left()).source());
        final var restoredHeader = (Addition) restoredMissing.right();
        final Fragment restoredFile = assertRestored(headerBranch, restoredHeader);
        assertSame(restoredFile.source(), assertRestored(headerValue, restoredHeader.left()).source());
        assertNotSame(restoredFile.source(),
            assertRestored(unnamedValue, restoredHeader.right()).source());
        assertSame(restoredRoot.source(), assertRestored(right, restored.right()).source());
    }

    @Test
    void detachedTreeStartsWithoutAContextAndGraphEdgesDoNotSupplyIt() throws JsonException {
        final var main = new StringSource("Main.cpp", "1 + 2");
        final var header = new StringSource("Include.hpp", "42");
        final var headerValue = new IntegerLiteral(header.fragment(0, 2), 42);
        final var root = new Addition(main.fragment(0, 5), headerValue,
            new IntegerLiteral(main.fragment(4, 5), 2));
        final var detachedLeaf = new IntegerLiteral(main.fragment(4, 5), 2);
        final var detached = new Addition(main.fragment(0, 5),
            new IntegerLiteral(main.fragment(0, 1), 1), detachedLeaf);
        final Graph graph = Graph.builder().setRoot(root)
            .addEdge(headerValue, detached, Relation.REFERS_TO).create();
        final String json = GraphSerializer.serialize(graph);
        final var jsonObject = Json.parse(json).objectValueOrThrow();
        final var detachedObject = jsonObject.element("detached").orElseThrow().arrayValueOrThrow()
            .get(0).objectValueOrThrow();
        assertEquals("Main.cpp", sourceName(detachedObject));
        assertTrue(object(child(detachedObject, "right"), "fragment").element("source").isEmpty());

        final Graph restored = restore(json);
        final var restoredRoot = (Addition) restored.root();
        final var restoredHeader = restoredRoot.left();
        assertRestored(headerValue, restoredHeader);
        final var edge = restored.edges(restoredHeader).iterator().next();
        assertEquals(Relation.REFERS_TO, edge.relation());
        final var restoredDetached = assertInstanceOf(Addition.class, edge.node());
        final Fragment range = assertRestored(detached, restoredDetached);
        assertSame(range.source(), assertRestored(detachedLeaf, restoredDetached.right()).source());
        assertNotSame(restoredRoot.fragment().orElseThrow().source(), range.source());
    }

    @Test
    void emitsTheNameWhenTheSourceInstanceChangesEvenIfTheNameIsUnchanged()
        throws JsonException {
        final var a = new StringSource("Same.cpp", "1 + 2");
        final var b = new StringSource("Same.cpp", "1");
        final var root = new Addition(a.fragment(0, 5),
            new IntegerLiteral(b.fragment(0, 1), 1), new IntegerLiteral(a.fragment(4, 5), 2));
        final String json = GraphSerializer.serialize(Graph.builder().setRoot(root).create());
        assertEquals("Same.cpp", sourceName(child(object(Json.parse(json).objectValueOrThrow(),
            "root"), "left")));
        final var restored = (Addition) restore(json).root();
        assertNotSame(restored.fragment().orElseThrow().source(),
            restored.left().fragment().orElseThrow().source());
    }

    @Test
    void readsOldNodesWithoutFragmentsButRejectsMalformedRanges() {
        final String prefix = "{\"root\":{\"id\":0,\"type\":\"integer\",\"properties\":{\"value\":\"1\"}";
        final String begin = "\"begin\":{\"line\":1,\"column\":1,\"offset\":0}";
        final String end = "\"end\":{\"line\":1,\"column\":2,\"offset\":1}";
        assertTrue(restore(prefix + "}}").root().fragment().isEmpty());
        for (final String range : new String[] {
            "null", "{" + begin + "," + end + "}",
            "{\"source\":\"\"," + begin + "}",
            "{\"source\":\"\"," + begin + "," + end.replace(":1}", ":0.5}") + "}",
            "{\"source\":\"\"," + begin.replace(":0}", ":2}") + "," + end + "}",
            "{\"source\":\"\"," + begin + "," + end.replace(":1}", ":2147483648}") + "}"
        }) {
            assertTrue(GraphDeserializer.deserialize(prefix + ",\"fragment\":" + range + "}}")
                .isEmpty(), range);
        }
    }

    private static Graph restore(final String json) {
        return GraphDeserializer.deserialize(json).orElseThrow();
    }

    private static Fragment assertRestored(final Node original, final Node restored) {
        final Fragment expected = original.fragment().orElseThrow();
        final Fragment actual = restored.fragment().orElseThrow();
        assertEquals(expected.begin(), actual.begin());
        assertEquals(expected.end(), actual.end());
        assertEquals(expected.source().name(), actual.source().name());
        assertInstanceOf(MetadataSource.class, actual.source());
        assertEquals("", actual.source().text(actual));
        return actual;
    }

    private static JsonObject object(final JsonObject parent, final String key) {
        return parent.element(key).orElseThrow().objectValueOrThrow();
    }

    private static JsonObject child(final JsonObject node, final String tag) {
        return object(node, "children").element(tag).orElseThrow().arrayValueOrThrow()
            .get(0).objectValueOrThrow();
    }

    private static String sourceName(final JsonObject node) {
        return object(node, "fragment").element("source").orElseThrow().stringValueOrThrow();
    }
}
