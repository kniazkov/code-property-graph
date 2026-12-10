/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.Node;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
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

    private static final Set<Edge> NO_EDGES = Collections.emptySet();
    private static final Map<String, String> NO_PROPERTIES = Collections.emptyMap();

    private final Node root;
    private final Map<Node, Set<Edge>> edges;
    private final Map<Node, Map<String, String>> properties;
    private final Set<Node> nodes;

    private Graph(
        final Node root,
        final Map<Node, Set<Edge>> edges,
        final Map<Node, Map<String, String>> properties
    ) {
        this.root = Objects.requireNonNull(root, "root");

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
        final Map<Node, Map<String, String>> propertyCopy = new LinkedHashMap<>();
        for (final Map.Entry<Node, Map<String, String>> entry : properties.entrySet()) {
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
     * Returns the outgoing relations of a node.
     *
     * @param node the source node
     * @return an immutable set of edges, possibly empty
     */
    public Set<Edge> edges(final Node node) {
        final Set<Edge> result = edges.get(node);
        return result == null ? NO_EDGES : result;
    }

    /**
     * Returns the extra properties attached to a node.
     *
     * @param node the node
     * @return an immutable map of properties, possibly empty
     */
    public Map<String, String> properties(final Node node) {
        final Map<String, String> result = properties.get(node);
        return result == null ? NO_PROPERTIES : result;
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
        for (final Map.Entry<Node, Map<String, String>> entry : properties.entrySet()) {
            builder.properties.put(entry.getKey(), new LinkedHashMap<>(entry.getValue()));
        }
        return builder;
    }

    /**
     * Builds an immutable {@link Graph}.
     */
    public static final class Builder {

        private Node root;
        private final Map<Node, Set<Edge>> edges = new LinkedHashMap<>();
        private final Map<Node, Map<String, String>> properties = new LinkedHashMap<>();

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
         * Attaches an extra property to a node.
         *
         * @param node  the node
         * @param name  the property name
         * @param value the property value
         * @return this builder
         */
        public Builder addProperty(final Node node, final String name, final String value) {
            Objects.requireNonNull(node, "node");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(value, "value");
            properties.computeIfAbsent(node, key -> new LinkedHashMap<>()).put(name, value);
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
         * Creates an immutable graph.
         *
         * @return the graph
         * @throws IllegalStateException if the builder is not in a valid state
         */
        public Graph create() {
            if (!valid()) {
                throw new IllegalStateException("Graph requires a root node");
            }
            return new Graph(root, edges, properties);
        }
    }
}
