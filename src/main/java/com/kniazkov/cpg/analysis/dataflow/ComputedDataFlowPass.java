/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import com.kniazkov.cpg.analysis.Pass;
import com.kniazkov.cpg.analysis.Writer;
import com.kniazkov.cpg.analysis.dataflow.DataFlowPass.Endpoint;
import com.kniazkov.cpg.analysis.dataflow.DataFlowPass.Fact;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Subscript;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Adapts the existing reaching-definition and call summaries to DFG publication. */
public final class ComputedDataFlowPass implements Pass {

    @Override
    public void run(final Graph graph, final Writer writer) {
        final var facts = new ArrayList<Fact>();
        final var positions = new IdentityHashMap<Node, Integer>();
        graph.nodes().forEach(node -> positions.put(node, positions.size()));
        for (final Node node : graph.nodes()) {
            if (node instanceof Function || node instanceof Constructor) {
                collect(graph, node, facts);
            }
        }
        // Summary maps and sets have no traversal order; stabilize the materialization input.
        final Comparator<Endpoint> ordering = Comparator
            .comparingInt((Endpoint endpoint) -> positions.getOrDefault(endpoint.origin(), -1))
            .thenComparingInt(endpoint -> positions.getOrDefault(endpoint.call(), -1))
            .thenComparingInt(endpoint -> positions.getOrDefault(endpoint.receiver(), -1));
        facts.sort(Comparator.comparing(Fact::source, ordering).thenComparing(Fact::consumer, ordering)
            .thenComparing(Fact::relation));
        new DataFlowPass(facts).run(graph, writer);
    }

    private static void collect(final Graph graph, final Node callable, final List<Fact> facts) {
        final Set<Node> reachable = reachable(graph, callable);
        final var reads = LocalReachingDefinitions.readSites(graph, callable);
        final var effects = callable instanceof Function function ? ReceiverCallFlow.details(graph, function)
            : Map.<MemberCall, ReceiverCallFlow.Detail>of();
        final var binding = new LocalReachingDefinitions.Binding(graph, callable, null);
        reads.forEach((read, definitions) -> {
            final Declarator receiver = binding.location(read) instanceof StorageLocation.Field field
                ? field.receiver() : null;
            definitions.forEach(source -> {
                if (receiver != null) {
                    // A write call can update more than one field; keep each field definition distinct.
                    final var field = (StorageLocation.Field) binding.location(read);
                    final Endpoint endpoint = fieldOrigin(facts, source, field, effects);
                    add(facts, endpoint, Endpoint.syntax(read), Relation.DFG_READ);
                } else {
                    add(facts, Endpoint.syntax(source), Endpoint.syntax(read), Relation.DFG_READ);
                }
            });
        });
        for (final Node point : reachable) {
            switch (point) {
                case Declarator decl -> {
                    // Reference binding and aggregate initialization are not scalar copies.
                    if (!LocalReachingDefinitions.referenceDeclarator(graph, decl) && !LocalReachingDefinitions.arrayDeclarator(graph, decl)
                        && !LocalReachingDefinitions.unprovedFunctionDeclarator(graph, decl)) {
                        decl.initializer().ifPresent(value -> syntax(facts, value, decl, Relation.DFG_INITIALIZES));
                    }
                }
                case Assignment assign when !indexedTarget(assign.left())
                    && !LocalReachingDefinitions.constPointerTarget(graph, assign.left())
                    && !LocalReachingDefinitions.unprovedFunctionPointerWrite(graph, assign) -> syntax(facts, assign.right(), assign, Relation.DFG_WRITE);
                case AdditionAssignment assign when !indexedTarget(assign.left())
                    && !LocalReachingDefinitions.unprovedFunctionPointerWrite(graph, assign) -> {
                    syntax(facts, assign.left(), assign, Relation.DFG_WRITE);
                    syntax(facts, assign.right(), assign, Relation.DFG_WRITE);
                }
                case PreIncrement inc when !indexedTarget(inc.operand()) -> syntax(facts, inc.operand(), inc, Relation.DFG_WRITE);
                case NamedCall call when callable instanceof Function function ->
                    DirectCallFlow.detail(graph, function, call).ifPresent(detail -> direct(facts, call, detail));
                default -> { }
            }
        }
        effects.forEach((call, detail) -> member(facts, call, detail, effects));
    }

    private static boolean indexedTarget(final Expression expression) {
        Expression target = expression;
        while (target instanceof Grouping group) {
            target = group.expression();
        }
        // The type of an element is known, not its modifiable storage or alias set.
        return target instanceof Subscript;
    }

    private static Endpoint fieldOrigin(final List<Fact> facts, final Node source, final StorageLocation.Field field,
                                        final Map<MemberCall, ReceiverCallFlow.Detail> effects) {
        final Declarator receiver = field.receiver();
        if (source instanceof MemberInitializer init) {
            final var occurrence = new Endpoint(init, null, receiver);
            init.arguments().forEach(argument -> add(facts, new Endpoint(argument, null, receiver),
                occurrence, Relation.DFG_INITIALIZES));
            return occurrence;
        }
        if (source instanceof MemberCall writer && effects.containsKey(writer)) {
            return new Endpoint(field.declaration(), writer, receiver);
        }
        return Endpoint.syntax(source);
    }

    private static void member(final List<Fact> facts, final MemberCall call, final ReceiverCallFlow.Detail detail,
                               final Map<MemberCall, ReceiverCallFlow.Detail> effects) {
        arguments(facts, call, detail.target(), detail.receiver());
        detail.effects().writeSources().forEach((field, sources) -> {
            final var write = new Endpoint(field.declaration(), call, detail.receiver());
            for (final Node source : sources) {
                if (source instanceof MemberCall prior && effects.containsKey(prior)) {
                    priorFields(detail, detail.symbolicWrites().getOrDefault(field, Set.of()), prior, effects)
                        .forEach(origin -> add(facts, fieldOrigin(facts, source, origin, effects), write, Relation.DFG_WRITE));
                } else {
                    add(facts, fieldOrigin(facts, source, field, effects), write, Relation.DFG_WRITE);
                }
            }
            detail.symbolicWrites().getOrDefault(field, Set.of()).forEach(source ->
                symbolicParameter(facts, source, detail.target(), call, detail.receiver(), write, Relation.DFG_WRITE));
        });
        for (final Node source : detail.effects().returnSources()) {
            if (source instanceof MemberCall writer && effects.containsKey(writer)) {
                priorFields(detail, detail.symbolicReturns(), writer, effects)
                    .forEach(field -> add(facts, fieldOrigin(facts, source, field, effects),
                        Endpoint.syntax(call), Relation.DFG_RETURN));
            } else if (source instanceof MemberInitializer init) {
                final var origin = new Endpoint(init, null, detail.receiver());
                init.arguments().forEach(argument -> add(facts, new Endpoint(argument, null, detail.receiver()),
                    origin, Relation.DFG_INITIALIZES));
                add(facts, origin, Endpoint.syntax(call), Relation.DFG_RETURN);
            } else {
                syntax(facts, source, call, Relation.DFG_RETURN);
            }
        }
        detail.symbolicReturns().forEach(source ->
            symbolicParameter(facts, source, detail.target(), call, detail.receiver(),
                Endpoint.syntax(call), Relation.DFG_RETURN));
    }

    private static List<StorageLocation.Field> priorFields(final ReceiverCallFlow.Detail detail,
            final Set<Node> symbolic, final MemberCall writer, final Map<MemberCall, ReceiverCallFlow.Detail> effects) {
        // A single call can write several fields; its identity alone does not identify a value.
        return symbolic.stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .map(field -> new StorageLocation.Field(detail.receiver(), field))
            .filter(field -> detail.incoming().definitionsAt(field).contains(writer))
            .filter(field -> effects.get(writer).effects().writeSources().containsKey(field)).toList();
    }

    private static void direct(final List<Fact> facts, final Call call, final DirectCallFlow.Detail detail) {
        final var target = detail.boundary().target();
        for (int index = 0; index < detail.argumentOrigins().size(); index++) {
            add(facts, Endpoint.valueSource(detail.argumentOrigins().get(index)),
                new Endpoint(target.parameters().get(index), call, null), Relation.DFG_ARGUMENT);
        }
        detail.boundary().returns().forEach((returned, sources) -> {
            final var result = new Endpoint(returned, call, null);
            sources.forEach(source -> add(facts, Endpoint.valueSource(source), result, Relation.DFG_RETURN));
            detail.symbolicReturns().getOrDefault(returned, Set.of()).forEach(source ->
                symbolicParameter(facts, source, target, call, null, result, Relation.DFG_RETURN));
            add(facts, result, Endpoint.syntax(call), Relation.DFG_RETURN);
        });
    }

    private static void arguments(final List<Fact> facts, final Call call, final Function target,
                                  final Declarator receiver) {
        for (int index = 0; index < call.arguments().size(); index++) {
            add(facts, Endpoint.syntax(call.arguments().get(index)),
                new Endpoint(target.parameters().get(index), call, receiver), Relation.DFG_ARGUMENT);
        }
    }

    private static void symbolicParameter(final List<Fact> facts, final Node origin, final Function target,
                                           final Call call, final Declarator receiver, final Endpoint consumer,
                                           final Relation relation) {
        if (target.parameters().contains(origin)) {
            add(facts, new Endpoint(origin, call, receiver), consumer, relation);
        }
    }

    private static Set<Node> reachable(final Graph graph, final Node owner) {
        final var seen = new HashSet<Node>();
        final var pending = new ArrayDeque<>(LocalReachingDefinitions.targets(graph, owner, Relation.HAS_ENTRY));
        while (!pending.isEmpty()) {
            final Node point = pending.pop();
            if (seen.add(point)) {
                pending.addAll(CfgSuccessors.of(graph, point));
                pending.addAll(LocalReachingDefinitions.targets(graph, point, Relation.CFG_EVALUATES));
            }
        }
        return seen;
    }

    private static void syntax(final List<Fact> facts, final Node from, final Node to, final Relation relation) {
        add(facts, Endpoint.syntax(from), Endpoint.syntax(to), relation);
    }

    private static void add(final List<Fact> facts, final Endpoint source, final Endpoint target,
                            final Relation relation) {
        facts.add(new Fact(source, target, relation));
    }
}
