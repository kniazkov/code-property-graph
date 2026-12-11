/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.Set;

/**
 * An immutable code property graph.
 *
 * <p>A graph consists of a root node, a set of relations between nodes, and
 * extra properties attached to nodes. Relations are grouped by their source
 * node; the source is the key of the map and each {@link Edge} stores the
 * target node and the relation kind.</p>
 *
 * <p>Node keys are matched by identity, because {@link Node} does not define
 * value equality.</p>
 */
public final class Graph {

    private final Node root;
    private final TreeParentIndex parents;
    private final Map<Node, Set<Edge>> edges;
    private final Map<Node, Map<Property<?>, Object>> properties;
    private final Set<Node> nodes;

    private Graph(
        final Node root,
        final Map<Node, Set<Edge>> edges,
        final Map<Node, ? extends Map<Property<?>, Object>> properties
    ) {
        this.root = Objects.requireNonNull(root, "root");
        this.parents = new TreeParentIndex(root);

        // Defensive copy: each outgoing edge set becomes immutable.
        final Map<Node, Set<Edge>> edgeCopy = new LinkedHashMap<>();
        for (final Map.Entry<Node, Set<Edge>> entry : edges.entrySet()) {
            edgeCopy.put(
                Objects.requireNonNull(entry.getKey(), "source"),
                Collections.unmodifiableSet(new LinkedHashSet<>(entry.getValue()))
            );
        }
        this.edges = Collections.unmodifiableMap(edgeCopy);

        // Defensive copy: each property map becomes immutable.
        final Map<Node, Map<Property<?>, Object>> propertyCopy = new LinkedHashMap<>();
        for (final var entry : properties.entrySet()) {
            propertyCopy.put(
                Objects.requireNonNull(entry.getKey(), "node"),
                Collections.unmodifiableMap(new LinkedHashMap<>(entry.getValue()))
            );
        }
        this.properties = Collections.unmodifiableMap(propertyCopy);

        // Nodes that have outgoing relations or extra properties.
        final Set<Node> nodeSet = new LinkedHashSet<>(this.edges.keySet());
        nodeSet.addAll(this.properties.keySet());
        this.nodes = Collections.unmodifiableSet(nodeSet);
    }

    /**
     * Creates a builder for a graph.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the root node.
     *
     * @return the root node
     */
    public Node root() {
        return root;
    }

    /**
     * Returns the structural parent of a node in the tree rooted at {@link #root()}.
     * Semantic edges do not participate in this lookup.
     *
     * @param node the node to look up by instance identity
     * @return the parent, or empty for the root or a node outside the tree
     */
    public Optional<Node> parent(final Node node) {
        return parents.parent(Objects.requireNonNull(node, "node"));
    }

    /**
     * Returns the outgoing relations of a node.
     *
     * @param node the source node
     * @return an immutable set of edges, possibly empty
     */
    public Set<Edge> edges(final Node node) {
        final Set<Edge> result = edges.get(node);
        return result == null ? Collections.emptySet() : result;
    }

    /**
     * Reads an own property first, falling back to pass results.
     *
     * @param node the node
     * @param key the property key
     * @param <T> the value type
     * @return the typed value, or empty if absent
     */
    public <T> Optional<T> property(final Node node, final Property<T> key) {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(key, "key");
        return node.property(key).or(() -> {
            final Map<Property<?>, Object> extra = properties.get(node);
            return extra == null ? Optional.empty()
                : Optional.ofNullable(key.valueType().cast(extra.get(key)));
        });
    }

    /**
     * Returns the union of a node's own properties and pass results.
     *
     * @param node the node
     * @return an immutable map, possibly empty
     */
    public Map<Property<?>, Object> properties(final Node node) {
        final Map<Property<?>, Object> own = node.properties();
        final Map<Property<?>, Object> extra = properties.get(node);
        if (extra == null) {
            return own;
        }
        if (own.isEmpty()) {
            return extra;
        }
        final Map<Property<?>, Object> union = new LinkedHashMap<>(extra);
        union.putAll(own);
        return Collections.unmodifiableMap(union);
    }

    /**
     * Returns all nodes that have outgoing relations or extra properties.
     *
     * @return an immutable set of nodes
     */
    public Set<Node> nodes() {
        return nodes;
    }

    /**
     * Returns a builder pre-filled with the current graph data.
     *
     * <p>The builder starts with the same root, relations, and properties, so
     * it can be used to derive a modified graph.</p>
     *
     * @return a builder initialized from this graph
     */
    public Builder edit() {
        final Builder builder = new Builder();
        builder.root = root;
        for (final Map.Entry<Node, Set<Edge>> entry : edges.entrySet()) {
            builder.edges.put(entry.getKey(), new LinkedHashSet<>(entry.getValue()));
        }
        for (final var entry : properties.entrySet()) {
            builder.properties.put(entry.getKey(), new ConcurrentHashMap<>(entry.getValue()));
        }
        return builder;
    }

    /**
     * Builds an immutable {@link Graph}.
     */
    public static final class Builder {

        private Node root;
        private final Map<Node, Set<Edge>> edges = new LinkedHashMap<>();
        private final ConcurrentMap<Node, ConcurrentMap<Property<?>, Object>> properties =
            new ConcurrentHashMap<>();

        private Builder() {
        }

        /**
         * Sets the root node.
         *
         * @param root the root node
         * @return this builder
         */
        public Builder setRoot(final Node root) {
            this.root = Objects.requireNonNull(root, "root");
            return this;
        }

        /**
         * Adds an outgoing relation from a source node.
         *
         * @param source the source node
         * @param edge   the relation
         * @return this builder
         */
        public Builder addEdge(final Node source, final Edge edge) {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(edge, "edge");
            edges.computeIfAbsent(source, key -> new LinkedHashSet<>()).add(edge);
            return this;
        }

        /**
         * Adds an outgoing relation from a source node to a target node.
         *
         * @param source   the source node
         * @param target   the target node
         * @param relation the relation kind
         * @return this builder
         */
        public Builder addEdge(final Node source, final Node target, final Relation relation) {
            return addEdge(source, new Edge(target, relation));
        }

        /**
         * Attaches a pass result to a node. Results can be written concurrently.
         * Repeating an equal value is allowed; a different value never replaces it.
         * Values must be immutable scalars: String, Boolean, Integer or Long.
         *
         * @param node the node
         * @param key the property key
         * @param value the non-null property value
         * @param <T> the value type
         * @return this builder
         * @throws IllegalArgumentException if the key is owned by the node type or
         *         the value has the wrong type or is not a supported immutable scalar
         * @throws IllegalStateException if the name or value conflicts with an existing entry
         */
        public <T> Builder addProperty(final Node node, final Property<T> key, final T value) {
            Objects.requireNonNull(node, "node");
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
            if (node.type().properties().stream().anyMatch(own -> own.name().equals(key.name()))) {
                throw new IllegalArgumentException("property belongs to the node type: " + key.name());
            }
            if (!key.valueType().equals(value.getClass())
                || !(value instanceof String || value instanceof Boolean
                    || value instanceof Integer || value instanceof Long)) {
                throw new IllegalArgumentException("unsupported property value: " + key.name());
            }
            PropertyRegistry.instance().register(key);
            final Object previous = properties
                .computeIfAbsent(node, ignored -> new ConcurrentHashMap<>())
                .putIfAbsent(key, value);
            if (previous != null && !previous.equals(value)) {
                throw new IllegalStateException("conflicting values for property: " + key.name());
            }
            return this;
        }

        /**
         * Tells whether the builder can produce a graph.
         *
         * @return {@code true} if the root node has been set
         */
        public boolean valid() {
            return root != null;
        }

        /**
         * Creates an immutable graph after the passes have finished writing their results.
         *
         * @return the graph
         * @throws IllegalStateException if the builder is not in a valid state
         * @throws IllegalArgumentException if the root tree contains a cycle or repeated node
         */
        public Graph create() {
            if (!valid()) {
                throw new IllegalStateException("Graph requires a root node");
            }
            return new Graph(root, edges, properties);
        }
    }
}
