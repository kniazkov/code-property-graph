/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Source;
import com.kniazkov.json.Json;
import com.kniazkov.json.JsonArray;
import com.kniazkov.json.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Serializes a {@link Graph} to JSON.
 *
 * <p>The resulting document contains the root node with nested child nodes,
 * a separate list of relations between nodes, and a separate map of extra
 * properties. Every node is assigned an integer identifier so that relations
 * and properties can refer to nodes by id.</p>
 *
 * <p>Nodes that are referenced by relations or properties but are not reachable
 * from the root are emitted in an additional {@code detached} array.</p>
 *
 * <p>Source fragments store coordinates, not source text. A fragment names
 * its source only when introducing it or switching from its parent's context.
 * An explicit empty name introduces an unnamed source.</p>
 */
public final class GraphSerializer {

    private final Map<Node, Integer> ids = new IdentityHashMap<>();
    private final Set<Node> tree = Collections.newSetFromMap(new IdentityHashMap<>());
    private int counter;

    private GraphSerializer() {
    }

    /**
     * Serializes a graph using two-space indentation.
     *
     * @param graph the graph to serialize
     * @return the JSON text
     */
    public static String serialize(final Graph graph) {
        return serialize(graph, "  ");
    }

    /**
     * Serializes a graph.
     *
     * @param graph       the graph to serialize
     * @param indentation the indentation string, or an empty string for compact
     *                    output
     * @return the JSON text
     */
    public static String serialize(final Graph graph, final String indentation) {
        Objects.requireNonNull(graph, "graph");
        Objects.requireNonNull(indentation, "indentation");
        return new GraphSerializer().toJson(graph, indentation);
    }

    private String toJson(final Graph graph, final String indentation) {
        // Assign identifiers to the root tree first, then to any nodes that
        // are only referenced by relations or properties.
        assignTree(graph.root());

        final List<Node> referenced = new ArrayList<>();
        for (final Node node : graph.nodes()) {
            referenced.add(node);
        }
        for (final Node node : graph.nodes()) {
            for (final Edge edge : graph.edges(node)) {
                referenced.add(edge.node());
            }
        }
        final List<Node> detached = new ArrayList<>();
        for (final Node node : referenced) {
            if (!ids.containsKey(node)) {
                assignSubtree(node);
                detached.add(node);
            }
        }

        final JsonObject json = new JsonObject();
        json.put("root", serializeNode(graph.root(), null));

        // Relations are stored separately from the node tree.
        final JsonArray edges = json.createArray("edges");
        for (final Node source : graph.nodes()) {
            for (final Edge edge : graph.edges(source)) {
                final JsonObject item = edges.createObject();
                item.addNumber("source", idOf(source));
                item.addNumber("target", idOf(edge.node()));
                item.addString("relation", edge.relation().name());
            }
        }

        // Extra graph properties are stored separately, keyed by node id.
        final JsonObject properties = json.createObject("properties");
        for (final Node node : graph.nodes()) {
            JsonObject item = null;
            for (final Map.Entry<Property<?>, Object> entry : graph.properties(node).entrySet()) {
                if (node.type().properties().contains(entry.getKey())) {
                    continue;
                }
                if (item == null) {
                    item = properties.createObject(String.valueOf(idOf(node)));
                }
                serializeProperty(item, entry.getKey(), entry.getValue());
            }
        }

        if (!detached.isEmpty()) {
            final JsonArray array = json.createArray("detached");
            for (final Node node : detached) {
                array.addElement(serializeNode(node, null));
            }
        }

        return Json.serialize(json, indentation);
    }

    /**
     * Assigns identifiers to a node and its descendants reachable from the
     * root, marking them as part of the tree.
     *
     * @param node the node to visit
     */
    private void assignTree(final Node node) {
        if (ids.containsKey(node)) {
            return;
        }
        ids.put(node, counter++);
        tree.add(node);
        for (final ChildDescriptor descriptor : node.type().children()) {
            for (final Node child : node.children(descriptor.tag())) {
                assignTree(child);
            }
        }
    }

    /**
     * Assigns identifiers to a detached node and its descendants.
     *
     * @param node the node to visit
     */
    private void assignSubtree(final Node node) {
        if (ids.containsKey(node)) {
            return;
        }
        ids.put(node, counter++);
        for (final ChildDescriptor descriptor : node.type().children()) {
            for (final Node child : node.children(descriptor.tag())) {
                assignSubtree(child);
            }
        }
    }

    private int idOf(final Node node) {
        final Integer id = ids.get(node);
        if (id == null) {
            final int value = counter++;
            ids.put(node, value);
            return value;
        }
        return id;
    }

    /**
     * Serializes a single node with its nested children.
     *
     * @param node the node to serialize
     * @param inheritedSource the source inherited from ancestors, or null
     * @return the JSON object describing the node
     */
    private JsonObject serializeNode(final Node node, final Source inheritedSource) {
        final JsonObject object = new JsonObject();
        object.addNumber("id", idOf(node));
        object.addString("type", node.type().name());

        final Fragment fragment = node.fragment().orElse(null);
        final Source source;
        if (fragment == null) {
            source = inheritedSource;
        } else {
            source = fragment.source();
            final JsonObject range = object.createObject("fragment");
            if (source != inheritedSource) {
                range.addString("source", source.name());
            }
            serializePosition(range.createObject("begin"), fragment.begin());
            serializePosition(range.createObject("end"), fragment.end());
        }

        final JsonObject properties = object.createObject("properties");
        for (final Map.Entry<Property<?>, Object> entry : node.properties().entrySet()) {
            serializeProperty(properties, entry.getKey(), entry.getValue());
        }

        final JsonObject children = object.createObject("children");
        for (final ChildDescriptor descriptor : node.type().children()) {
            final List<Node> list = node.children(descriptor.tag());
            if (!list.isEmpty()) {
                final JsonArray array = children.createArray(descriptor.tag());
                for (final Node child : list) {
                    array.addElement(serializeNode(child, source));
                }
            }
        }
        return object;
    }

    private static void serializeProperty(
        final JsonObject object, final Property<?> key, final Object value
    ) {
        switch (key.valueType().cast(value)) {
            case String text -> object.addString(key.name(), text);
            case Boolean flag -> object.addBoolean(key.name(), flag);
            case Integer number -> object.addNumber(key.name(), number.longValue());
            case Long number -> object.addNumber(key.name(), number.longValue());
            default -> throw new IllegalArgumentException("unsupported property type: " + key.name());
        }
    }

    private static void serializePosition(final JsonObject object, final Position position) {
        object.addNumber("line", position.line());
        object.addNumber("column", position.column());
        object.addNumber("offset", position.offset());
    }
}
