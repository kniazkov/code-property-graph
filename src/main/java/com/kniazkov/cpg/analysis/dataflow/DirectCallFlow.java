/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import com.kniazkov.cpg.analysis.CallableClauseProof;
import com.kniazkov.cpg.analysis.EffectiveDefaultContexts;

import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.MemberAccess;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Return;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Traces argument and result origins across resolved, non-recursive direct calls without publishing graph edges. */
public final class DirectCallFlow {

    private DirectCallFlow() {
    }

    /**
     * Computes the argument sources and possible value returns for one reachable call site.
     * The graph must contain CFG, binding and call edges. Unresolved, indirect, or unsupported calls
     * have no boundary; when used inside another expression, their results remain opaque sources.
     *
     * @param graph prepared graph
     * @param caller function containing the call
     * @param call call site to analyze
     * @return the call-specific boundary, when a unique supported target with a body is available
     */
    public static Optional<Boundary> forCall(final Graph graph, final Function caller, final Call call) {
        final var query = new Query(graph);
        if (!query.facts(caller).points().contains(call)) {
            return Optional.empty();
        }
        return query.boundary(caller, call, Set.of(caller), new HashSet<>());
    }

    static Optional<Detail> detail(final Graph graph, final Function caller, final Call call) {
        final var query = new Query(graph);
        if (!query.facts(caller).points().contains(call)) {
            return Optional.empty();
        }
        final var boundary = query.boundary(caller, call, Set.of(caller), new HashSet<>());
        return boundary.map(result -> {
            final var symbolic = new HashMap<Return, Set<Node>>();
            result.returns().keySet().forEach(returned -> returned.expression().ifPresent(value ->
                symbolic.put(returned, query.sources(result.target(), value,
                    Set.of(caller, result.target()), new HashSet<>()))));
            return new Detail(result, Map.copyOf(symbolic), query.argumentOrigins(caller, call, result.target()));
        });
    }

    record Detail(Boundary boundary, Map<Return, Set<Node>> symbolicReturns, List<Node> argumentOrigins) {
    }

    /**
     * Caller-specific sources at a call boundary.
     *
     * @param target directly resolved function
     * @param arguments argument sources in parameter order
     * @param returns sources for each reachable value return, expressed in the caller's context
     */
    public record Boundary(Function target, List<Set<Node>> arguments, Map<Return, Set<Node>> returns) {

        /** Takes immutable snapshots of all source collections. */
        public Boundary {
            arguments = arguments.stream().map(Set::copyOf).toList();
            final var snapshot = new HashMap<Return, Set<Node>>();
            returns.forEach((point, sources) -> snapshot.put(point, Set.copyOf(sources)));
            returns = Map.copyOf(snapshot);
        }

        /** Returns the union of possible origins of this call's value. */
        public Set<Node> resultSources() {
            final var sources = new HashSet<Node>();
            returns.values().forEach(sources::addAll);
            return Set.copyOf(sources);
        }
    }

    private static final class Query {
        private final Graph graph;
        private final Map<Function, Facts> localFacts = new HashMap<>();
        private final EffectiveDefaultContexts defaults;

        Query(final Graph graph) {
            this.graph = graph;
            this.defaults = new EffectiveDefaultContexts(graph);
        }

        Facts facts(final Function function) {
            return localFacts.computeIfAbsent(function, key -> {
                final var pending = new ArrayDeque<>(targets(key, Relation.HAS_ENTRY));
                final var points = new HashSet<Node>();
                while (!pending.isEmpty()) {
                    final var point = pending.removeFirst();
                    if (points.add(point)) {
                        pending.addAll(CfgSuccessors.of(graph, point));
                        // Operand membership means the region runs, not that control enters a different function.
                        pending.addAll(targets(point, Relation.CFG_EVALUATES));
                    }
                }
                return new Facts(points, LocalReachingDefinitions.readSites(graph, key));
            });
        }

        Optional<Boundary> boundary(final Function caller, final Call call, final Set<Function> stack,
                                    final Set<Node> path) {
            if (!(call instanceof NamedCall || call instanceof MemberCall)) {
                return Optional.empty();
            }
            final var calls = targets(call, Relation.CALLS);
            if (calls.size() != 1 || !(calls.getFirst() instanceof Function target) || stack.contains(target)
                || target.bodyOptional().isEmpty() || target.isVariadic() || CallableClauseProof.possibleVoidAlias(graph, target.parameters())
                || targets(target, Relation.HAS_ENTRY).size() != 1) {
                return Optional.empty();
            }
            final var origins = argumentOrigins(caller, call, target);
            if (origins.size() != target.parameters().size()
                || origins.isEmpty() && !call.arguments().isEmpty()) return Optional.empty();
            final var args = origins.stream().map(arg -> sources(caller, arg, stack, path)).toList();
            final var calleeStack = new HashSet<>(stack);
            calleeStack.add(target);
            final var returns = new HashMap<Return, Set<Node>>();
            for (final Node point : facts(target).points()) {
                if (point instanceof Return returned && returned.expression().isPresent()) {
                    final var symbolic = sources(target, returned.expression().orElseThrow(), calleeStack, path);
                    final var instantiated = new HashSet<Node>();
                    for (final Node source : symbolic) {
                        final int position = target.parameters().indexOf(source);
                        if (position >= 0) {
                            // Only the formal parameters of this target are substituted at this call site.
                            instantiated.addAll(args.get(position));
                        } else {
                            instantiated.add(source);
                        }
                    }
                    returns.put(returned, instantiated);
                }
            }
            return Optional.of(new Boundary(target, args, returns));
        }

        List<Node> argumentOrigins(final Function caller, final Call call, final Function target) {
            if (target.parameters().size() == call.arguments().size()) {
                return List.copyOf(call.arguments());
            }
            if (!(call instanceof NamedCall named)) return List.of();
            return defaults.inspect(caller, named).filter(plan -> plan.target().orElse(null) == target)
                .map(plan -> plan.slots().stream().map(slot -> switch (slot) {
                    case EffectiveArguments.Written value -> (Node) value.source();
                    // The application is the opaque, invocation-specific value. Never read
                    // or execute the stored expression in either declaration or caller state.
                    case EffectiveArguments.Defaulted value -> (Node) value.application();
                }).toList()).orElseGet(List::of);
        }

        Set<Node> sources(final Function owner, final Node point, final Set<Function> stack, final Set<Node> path) {
            if (!path.add(point)) {
                // A loop-carried reaching write can refer back to the same read. Other incoming origins still count.
                return Set.of();
            }
            try {
                return switch (point) {
                    case AddressOf address -> Set.of(address); // Address identity, not the stored value of the entity.
                    case Parameter parameter -> Set.of(parameter);
                    case Declarator declaration -> declaration.initializer()
                        .map(value -> sources(owner, value, stack, path)).orElseGet(Set::of);
                    case Assignment assign -> sources(owner, assign.right(), stack, path);
                    case AdditionAssignment assign -> collect(owner, List.of(assign.left(), assign.right()),
                        stack, path);
                    case PreIncrement inc -> sources(owner, inc.operand(), stack, path);
                    case Call call -> boundary(owner, call, stack, path).map(Boundary::resultSources)
                        .orElseGet(() -> Set.of(call));
                    case MemberAccess member -> Set.of(member); // Field/call effects are outside this boundary pass.
                    case Conditional conditional -> collect(owner, List.of(conditional.whenTrue(),
                        conditional.whenFalse()), stack, path);
                    case Expression expression -> expressionSources(owner, expression, stack, path);
                    default -> Set.of(point);
                };
            } finally {
                path.remove(point);
            }
        }

        private Set<Node> expressionSources(final Function owner, final Expression expression,
                                            final Set<Function> stack, final Set<Node> path) {
            final var reaching = facts(owner).reads().get(expression);
            if (reaching != null) {
                return collect(owner, reaching, stack, path);
            }
            final var operands = expression.type().children().stream()
                .flatMap(role -> expression.children(role.tag()).stream()).filter(Expression.class::isInstance)
                .toList();
            return operands.isEmpty() ? Set.of(expression) : collect(owner, operands, stack, path);
        }

        private Set<Node> collect(final Function owner, final Iterable<? extends Node> inputs,
                                  final Set<Function> stack, final Set<Node> path) {
            final var result = new HashSet<Node>();
            for (final Node input : inputs) {
                result.addAll(sources(owner, input, stack, path));
            }
            return result;
        }

        private List<Node> targets(final Node point, final Relation relation) {
            return graph.edges(point).stream().filter(edge -> edge.relation() == relation).map(Edge::node).toList();
        }
    }

    private record Facts(Set<Node> points, Map<Expression, Set<Node>> reads) {
    }
}
