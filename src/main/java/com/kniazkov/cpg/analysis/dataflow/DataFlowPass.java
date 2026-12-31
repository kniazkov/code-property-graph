/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import com.kniazkov.cpg.analysis.Pass;
import com.kniazkov.cpg.analysis.EffectiveDefaultContexts;
import com.kniazkov.cpg.analysis.Writer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.DataFlowOccurrence;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.DefaultApplication;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Return;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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

        /** An opaque default application owns its context already; no second wrapper is needed. */
        public static Endpoint valueSource(final Node origin) {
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
            if (consumer.origin() instanceof DefaultApplication
                || source.origin() instanceof DefaultApplication && (source.call() != null || source.receiver() != null
                    || relation != Relation.DFG_ARGUMENT && relation != Relation.DFG_RETURN)) {
                throw new IllegalArgumentException("An opaque default is only an unwrapped argument/result source");
            }
        }
    }

    @Override
    public void run(final Graph graph, final Writer writer) {
        final Map<Endpoint, Node> occurrences = new HashMap<>();
        final var defaults = new EffectiveDefaultContexts(graph);
        final Map<NamedCall, Optional<DirectCallFlow.Boundary>> boundaries = new IdentityHashMap<>();
        for (final Fact fact : facts) {
            if (fact.source().origin() instanceof DefaultApplication application) {
                checkDefaultConsumer(graph, fact, application, boundaries);
            }
            final Node source = materialize(graph, writer, occurrences, defaults, fact.source());
            final Node consumer = materialize(graph, writer, occurrences, defaults, fact.consumer());
            writer.addEdge(source, consumer, fact.relation());
        }
    }

    private static void checkDefaultConsumer(final Graph graph, final Fact fact, final DefaultApplication application,
            final Map<NamedCall, Optional<DirectCallFlow.Boundary>> boundaries) {
        final var consumer = fact.consumer();
        if (!(consumer.call() instanceof NamedCall call) || consumer.receiver() != null) {
            throw new IllegalArgumentException("An opaque default flows only into a direct invocation occurrence");
        }
        final var calls = graph.edges(call).stream().filter(edge -> edge.relation() == Relation.CALLS)
            .map(edge -> edge.node()).toList();
        if (calls.size() != 1 || !(calls.getFirst() instanceof Function target) || target.bodyOptional().isEmpty()) {
            throw new IllegalArgumentException("Expected the actual direct target with its own body");
        }
        if (fact.relation() == Relation.DFG_ARGUMENT) {
            if (!graph.incoming(application, Relation.HAS_DEFAULT_APPLICATION).equals(Set.of(call))
                || application.position() >= target.parameters().size()
                || consumer.origin() != target.parameters().get(application.position())
                || !(consumer.origin() instanceof Parameter)) {
                throw new IllegalArgumentException("Expected the application's own formal parameter occurrence");
            }
        } else {
            // A nested direct-call summary may pass this value on to another return occurrence.
            // It still cannot flow into arbitrary syntax or a provenance endpoint.
            if (!(consumer.origin() instanceof Return)) throw new IllegalArgumentException("Expected a return occurrence");
            if (owner(graph, consumer.origin()) != target) {
                throw new IllegalArgumentException("Expected a return of the actual target");
            }
            final var boundary = boundaries.computeIfAbsent(call, invocation -> {
                final Function caller = owner(graph, invocation);
                return caller == null ? Optional.empty() : DirectCallFlow.forCall(graph, caller, invocation);
            });
            if (boundary.isEmpty() || !boundary.get().returns()
                .getOrDefault((Return) consumer.origin(), Set.of()).contains(application)) {
                throw new IllegalArgumentException("The proved call return does not consume this application");
            }
        }
    }

    private static Function owner(final Graph graph, final Node point) {
        for (Node current = point; current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof Function function) return function;
        }
        return null;
    }

    private static Node materialize(final Graph graph, final Writer writer, final Map<Endpoint, Node> occurrences,
                                    final EffectiveDefaultContexts defaults, final Endpoint endpoint) {
        if (endpoint.origin() instanceof DefaultApplication application) {
            // No arbitrary detached nodes, fabricated applications or provenance masquerading as value flow.
            if (endpoint.call() != null || endpoint.receiver() != null || !defaults.contains(application)) {
                throw new IllegalArgumentException("Expected a proved actual default application");
            }
            return application;
        }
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
