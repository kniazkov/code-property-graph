/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.PropertyRegistry;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.Cardinality;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.ErrorParameters;
import com.kniazkov.cpg.tree.CharacterCodes;
import com.kniazkov.cpg.tree.StringPartCodes;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.MetadataSource;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Source;
import com.kniazkov.cpg.tree.Type;
import com.kniazkov.cpg.tree.TypeFactory;
import com.kniazkov.json.Json;
import com.kniazkov.json.JsonArray;
import com.kniazkov.json.JsonElement;
import com.kniazkov.json.JsonException;
import com.kniazkov.json.JsonObject;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Deserializes a {@link Graph} from JSON produced by {@link GraphSerializer}.
 *
 * <p>Node types are resolved through the {@link TypeFactory} singleton. If the
 * document is malformed or the graph cannot be assembled, the result is an
 * empty {@link Optional}.</p>
 *
 * <p>Fragments restore their coordinates and source names without loading any
 * source text. Nodes without a fragment pass the inherited context through
 * unchanged.</p>
 */
public final class GraphDeserializer {

    private final Map<Integer, Node> nodes = new HashMap<>();
    private final Set<Node> instances = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Graph.Builder graph = Graph.builder();

    private GraphDeserializer() {
    }

    /**
     * Deserializes a graph from JSON.
     *
     * @param json the JSON text
     * @return the graph, or an empty {@link Optional} if it cannot be built
     */
    public static Optional<Graph> deserialize(final String json) {
        Objects.requireNonNull(json, "json");
        try {
            return Optional.of(deserializeOrThrow(json));
        } catch (final JsonException | RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Deserializes a graph and reports invalid data to the caller.
     *
     * @param json the JSON text
     * @return the decoded graph
     * @throws JsonException if JSON parsing fails
     * @throws IllegalArgumentException if graph data is invalid
     */
    public static Graph deserializeOrThrow(final String json) throws JsonException {
        Objects.requireNonNull(json, "json");
        try {
            final JsonObject object = Json.parse(json).objectValueOrThrow();
            return new GraphDeserializer().build(object);
        } catch (final IllegalArgumentException exception) {
            throw exception;
        } catch (final RuntimeException exception) {
            throw new IllegalArgumentException("invalid graph: " + exception.getMessage(), exception);
        }
    }

    private Graph build(final JsonObject json) {
        final JsonObject rootObject = object(json.element("root").orElseThrow());
        final Node root = deserializeNode(rootObject, null);

        // Detached nodes are not nested in the root tree, so they are built
        // separately before relations and properties are resolved.
        final Optional<JsonElement> detachedElement = json.element("detached");
        if (detachedElement.isPresent()) {
            final JsonArray detached = array(detachedElement.get());
            for (int index = 0; index < detached.size(); index++) {
                deserializeNode(object(detached.get(index)), null);
            }
        }

        graph.setRoot(root);

        final Optional<JsonElement> edgesElement = json.element("edges");
        if (edgesElement.isPresent()) {
            final JsonArray edges = array(edgesElement.get());
            for (int index = 0; index < edges.size(); index++) {
                final JsonObject edge = object(edges.get(index));
                final int sourceId = integer(edge.element("source").orElseThrow());
                final int targetId = integer(edge.element("target").orElseThrow());
                final String relationName = string(edge.element("relation").orElseThrow());
                final Relation relation;
                try {
                    relation = Relation.valueOf(relationName);
                } catch (final IllegalArgumentException exception) {
                    throw new IllegalArgumentException("unknown relation: " + relationName);
                }
                final Node source = requireNode(sourceId);
                final Node target = requireNode(targetId);
                // Old files duplicated the declaration's child role as a DECLARES edge.
                if (relation == Relation.DECLARES && source instanceof Declaration declaration
                    && declaration.declarators().stream().anyMatch(child -> child == target)) {
                    continue;
                }
                graph.addEdge(source, target, relation);
            }
        }

        final Optional<JsonElement> propertiesElement = json.element("properties");
        if (propertiesElement.isPresent()) {
            final JsonObject properties = object(propertiesElement.get());
            for (final Map.Entry<String, JsonElement> entry : properties.entrySet()) {
                final int id = Integer.parseInt(entry.getKey());
                final Node node = requireNode(id);
                final JsonObject values = object(entry.getValue());
                for (final Map.Entry<String, JsonElement> value : values.entrySet()) {
                    final Property<?> key = PropertyRegistry.instance().byName(value.getKey())
                        .orElseThrow(() ->
                            new IllegalArgumentException("unknown graph property: " + value.getKey()));
                    addGraphProperty(node, key, value.getValue());
                }
            }
        }

        if (!graph.valid()) {
            throw new IllegalStateException("graph is not valid");
        }
        return graph.create();
    }

    private Node deserializeNode(final JsonObject object, final Source inheritedSource) {
        final int id = integer(object.element("id").orElseThrow());
        if (nodes.containsKey(id)) {
            throw new IllegalArgumentException("duplicate node definition for id: " + id);
        }
        // Reserve the id before descending, so a child cannot reuse an ancestor's id.
        nodes.put(id, null);
        final String typeName = string(object.element("type").orElseThrow());
        final Type type = TypeFactory.instance().byName(typeName)
            .orElseThrow(() -> new IllegalArgumentException("unknown type: " + typeName));
        final Builder builder = type.builder();

        final Optional<JsonElement> fragmentElement = object.element("fragment");
        final Source source;
        if (fragmentElement.isPresent()) {
            final JsonObject range = object(fragmentElement.orElseThrow());
            final Optional<JsonElement> name = range.element("source");
            source = name.isPresent()
                ? new MetadataSource(string(name.orElseThrow()))
                : inheritedSource;
            if (source == null) {
                throw new IllegalArgumentException("fragment has no source context");
            }
            builder.setFragment(new Fragment(source,
                deserializePosition(object(range.element("begin").orElseThrow())),
                deserializePosition(object(range.element("end").orElseThrow()))));
        } else {
            source = inheritedSource;
        }

        final Optional<JsonElement> propertiesElement = object.element("properties");
        if (propertiesElement.isPresent()) {
            final JsonObject properties = object(propertiesElement.get());
            for (final Map.Entry<String, JsonElement> entry : properties.entrySet()) {
                final Property<?> key = type.properties().stream()
                    .filter(property -> property.name().equals(entry.getKey()))
                    .findFirst().orElseThrow(() ->
                        new IllegalArgumentException("unknown property: " + entry.getKey()));
                if (!setNodeProperty(builder, key, entry.getValue())) {
                    throw new IllegalArgumentException("rejected property: " + entry.getKey());
                }
            }
        }

        final JsonObject children = object.element("children")
            .map(GraphDeserializer::object).orElseGet(JsonObject::new);
        for (final Map.Entry<String, JsonElement> entry : children.entrySet()) {
            final JsonArray array = array(entry.getValue());
            final List<Node> list = new ArrayList<>(array.size());
            for (int index = 0; index < array.size(); index++) {
                list.add(deserializeNode(object(array.get(index)), source));
            }
            setChildren(builder, entry.getKey(), list);
        }

        // The writer omits empty child arrays. Only a declared list gets an
        // empty value here; singleton slots still follow the builder's rules.
        // Legacy translation units have separate function/class roles. Their builder merges
        // those buckets instead of receiving a synthetic empty canonical declaration list.
        final boolean legacyUnit = type == TranslationUnit.TYPE
            && (children.element(Identifiers.FUNCTION).isPresent() || children.element(Identifiers.CPP_CLASS).isPresent());
        for (final ChildDescriptor descriptor : type.children()) {
            if (descriptor.cardinality() == Cardinality.LIST
                && children.element(descriptor.tag()).isEmpty() && !legacyUnit) {
                setChildren(builder, descriptor.tag(), List.of());
            }
        }

        if (!builder.valid()) {
            throw new IllegalStateException("incomplete node: " + typeName);
        }
        final Node node = builder.create();
        if (!instances.add(node)) {
            throw new IllegalArgumentException("builder reused a node instance for id: " + id);
        }
        nodes.put(id, node);
        return node;
    }

    private <T> void addGraphProperty(
        final Node node, final Property<T> key, final JsonElement value
    ) {
        graph.addProperty(node, key, readProperty(key, value));
    }

    private static <T> boolean setNodeProperty(
        final Builder builder, final Property<T> key, final JsonElement value
    ) {
        return builder.setProperty(key, readProperty(key, value));
    }

    private static <T> T readProperty(final Property<T> key, final JsonElement value) {
        final Class<T> valueType = key.valueType();
        try {
            if (valueType.equals(String.class)) {
                return valueType.cast(value.stringValueOrThrow());
            }
            if (valueType.equals(Boolean.class)) {
                return valueType.cast(value.booleanValueOrThrow());
            }
            if (valueType.equals(Integer.class)) {
                return valueType.cast(value.intValueOrThrow());
            }
            if (valueType.equals(Long.class)) {
                return valueType.cast(value.longValueOrThrow());
            }
            if (valueType.equals(BigInteger.class)) {
                return valueType.cast(value.decimalValueOrThrow().toBigIntegerExact());
            }
            if (valueType.equals(CharacterCodes.class)) {
                final var codes = new ArrayList<BigInteger>();
                for (final JsonElement code : array(value)) {
                    codes.add(code.decimalValueOrThrow().toBigIntegerExact());
                }
                return valueType.cast(new CharacterCodes(codes));
            }
            if (valueType.equals(StringPartCodes.class)) {
                final var codes = new ArrayList<BigInteger>();
                for (final JsonElement code : array(value)) {
                    codes.add(code.decimalValueOrThrow().toBigIntegerExact());
                }
                return valueType.cast(new StringPartCodes(codes));
            }
            if (valueType.equals(ErrorParameters.class)) {
                final var parameters = new ArrayList<String>();
                for (final JsonElement parameter : array(value)) {
                    parameters.add(parameter.stringValueOrThrow());
                }
                return valueType.cast(new ErrorParameters(parameters));
            }
        } catch (final RuntimeException exception) {
            throw new IllegalArgumentException("invalid value for property '" + key.name()
                + "': expected " + valueType.getSimpleName(), exception);
        }
        throw new IllegalArgumentException("unsupported property type: " + key.name());
    }

    private static void setChildren(
        final Builder builder, final String tag, final List<Node> children
    ) {
        if (!builder.setChildren(tag, children)) {
            throw new IllegalArgumentException("rejected children: " + tag);
        }
    }

    private static Position deserializePosition(final JsonObject object) {
        return new Position(
            object.element("line").orElseThrow().decimalValueOrThrow().intValueExact(),
            object.element("column").orElseThrow().decimalValueOrThrow().intValueExact(),
            object.element("offset").orElseThrow().decimalValueOrThrow().intValueExact()
        );
    }

    private Node requireNode(final int id) {
        final Node node = nodes.get(id);
        if (node == null) {
            throw new IllegalArgumentException("unknown node id: " + id);
        }
        return node;
    }

    private static JsonObject object(final JsonElement element) {
        return element.objectValueOrThrow();
    }

    private static JsonArray array(final JsonElement element) {
        return element.arrayValueOrThrow();
    }

    private static int integer(final JsonElement element) {
        return element.intValueOrThrow();
    }

    private static String string(final JsonElement element) {
        return element.stringValueOrThrow();
    }
}
