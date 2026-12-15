/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import com.kniazkov.cpg.analysis.Pass;
import com.kniazkov.cpg.analysis.Writer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.DataFlowOccurrence;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Node;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Publishes already-computed data-flow facts, without rerunning semantic analyses. */
public final class DataFlowPass implements Pass {

    private final List<Fact> facts;

    /** Takes an immutable snapshot of the prepared facts. */
    public DataFlowPass(final List<Fact> facts) {
        this.facts = List.copyOf(facts);
    }

    /** A flow endpoint identified by syntax and, when needed, receiver and/or invocation. */
    public record Endpoint(Node origin, Call call, Declarator receiver) {

        public Endpoint {
            Objects.requireNonNull(origin, "origin");
        }

        /** An occurrence that needs no disambiguating context. */
        public static Endpoint syntax(final Node origin) {
            return new Endpoint(origin, null, null);
        }

        @Override
        public boolean equals(final Object other) {
            return other instanceof Endpoint e && origin == e.origin && call == e.call && receiver == e.receiver;
        }

        @Override
        public int hashCode() {
            return Objects.hash(System.identityHashCode(origin), System.identityHashCode(call),
                System.identityHashCode(receiver));
        }
    }

    /** A directed dependency from a source to a consumer. */
    public record Fact(Endpoint source, Endpoint consumer, Relation relation) {

        public Fact {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(consumer, "consumer");
            if (!Objects.requireNonNull(relation, "relation").isDataFlow()) {
                throw new IllegalArgumentException("Expected a data-flow relation: " + relation);
            }
        }
    }

    @Override
    public void run(final Graph graph, final Writer writer) {
        final Map<Endpoint, Node> occurrences = new HashMap<>();
        for (final Fact fact : facts) {
            final Node source = materialize(graph, writer, occurrences, fact.source());
            final Node consumer = materialize(graph, writer, occurrences, fact.consumer());
            writer.addEdge(source, consumer, fact.relation());
        }
    }

    private static Node materialize(final Graph graph, final Writer writer, final Map<Endpoint, Node> occurrences,
                                    final Endpoint endpoint) {
        if (!graph.treeNodes().contains(endpoint.origin())
            || endpoint.call() != null && !graph.treeNodes().contains(endpoint.call())
            || endpoint.receiver() != null && !graph.treeNodes().contains(endpoint.receiver())) {
            throw new IllegalArgumentException("A data-flow endpoint must refer to syntax in the input graph");
        }
        if (endpoint.call() == null && endpoint.receiver() == null) {
            return endpoint.origin();
        }
        // Never flow through the provenance links: shared syntax is not shared storage or a shared invocation.
        return occurrences.computeIfAbsent(endpoint, key -> {
            final var occurrence = new DataFlowOccurrence(key.origin().fragment().orElse(null));
            writer.addEdge(occurrence, key.origin(), Relation.FLOW_ORIGIN);
            if (key.call() != null) {
                writer.addEdge(occurrence, key.call(), Relation.FLOW_CALL);
            }
            if (key.receiver() != null) {
                writer.addEdge(occurrence, key.receiver(), Relation.FLOW_RECEIVER);
            }
            return occurrence;
        });
    }

    /** Finds the immediate value sources of a consumer, excluding provenance and non-DFG edges. */
    public static Set<Node> sources(final Graph graph, final Node consumer) {
        final Set<Node> sources = Collections.newSetFromMap(new IdentityHashMap<>());
        for (final Relation relation : Relation.values()) {
            if (relation.isDataFlow()) {
                sources.addAll(graph.incoming(consumer, relation));
            }
        }
        return Collections.unmodifiableSet(sources);
    }
}
