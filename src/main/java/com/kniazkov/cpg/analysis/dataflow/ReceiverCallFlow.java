/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import com.kniazkov.cpg.analysis.CallableClauseProof;

import com.kniazkov.cpg.analysis.dataflow.LocalReachingDefinitions.Binding;
import com.kniazkov.cpg.analysis.dataflow.ReachingDefinitions.State;
import com.kniazkov.cpg.analysis.dataflow.StorageLocation.Field;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberAccess;
import com.kniazkov.cpg.tree.MemberAccessKind;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Field effects of the supported direct, non-nested member calls on distinct local objects. */
public final class ReceiverCallFlow {

    private ReceiverCallFlow() {
    }

    /**
     * Computes possible field definitions and value sources at each supported reachable member call.
     *
     * @param graph prepared CFG, name, type and call links
     * @param caller caller owning the local objects
     * @return immutable call-specific effects and returned value sources
     */
    public static Map<MemberCall, Invocation> analyze(final Graph graph, final Function caller) {
        final var results = new HashMap<MemberCall, Invocation>();
        details(graph, caller).forEach((call, detail) -> results.put(call, detail.effects()));
        return Map.copyOf(results);
    }

    static Map<MemberCall, Detail> details(final Graph graph, final Function caller) {
        final var session = new Session(new Binding(graph, caller, null));
        final var solved = LocalReachingDefinitions.solve(session.caller, Map.of(), session);
        final var result = new HashMap<MemberCall, Detail>();
        solved.inputs().forEach((point, in) -> {
            if (point instanceof MemberCall call) {
                session.summary(call).ifPresent(summary -> {
                    final var symbolic = new HashMap<Field, Set<Node>>();
                    summary.writes().forEach((field, write) -> symbolic.put(field, write.origins()));
                    result.put(call, new Detail(summary.target(), summary.receiver(),
                        session.instantiate(call, summary, in), Map.copyOf(symbolic), summary.returns(), in));
                });
            }
        });
        return Map.copyOf(result);
    }

    record Detail(Function target, Declarator receiver, Invocation effects,
                  Map<Field, Set<Node>> symbolicWrites, Set<Node> symbolicReturns,
                  State<StorageLocation, Node> incoming) {
    }

    /**
     * One invocation's effects in the caller's context. A written field receives the call site as a
     * definition; a path without the write instead preserves that field's previous definitions.
     *
     * @param fieldsAfter definitions after the call for the particular receiver
     * @param writeSources input origins contributing to the newly written field values
     * @param returnSources origins of reachable return values
     */
    public record Invocation(Map<Field, Set<Node>> fieldsAfter, Map<Field, Set<Node>> writeSources,
                             Set<Node> returnSources) {

        /** Takes immutable snapshots. */
        public Invocation {
            fieldsAfter = freeze(fieldsAfter);
            writeSources = freeze(writeSources);
            returnSources = Set.copyOf(returnSources);
        }

        private static Map<Field, Set<Node>> freeze(final Map<Field, Set<Node>> map) {
            final var copy = new HashMap<Field, Set<Node>>();
            map.forEach((location, definitions) -> copy.put(location, Set.copyOf(definitions)));
            return Map.copyOf(copy);
        }
    }

    static final class Session {
        private final Binding caller;
        private final Map<MemberCall, Optional<Summary>> summaries = new HashMap<>();

        Session(final Binding caller) {
            this.caller = caller;
        }

        State<StorageLocation, Node> transfer(final ReachingDefinitions<StorageLocation, Node> lattice,
                                              final MemberCall call, final State<StorageLocation, Node> in) {
            final var summary = summary(call);
            if (summary.isEmpty() || summary.orElseThrow().writes().isEmpty()) {
                return in;
            }
            final var out = new HashMap<>(in.definitions());
            summary.orElseThrow().writes().forEach((location, write) ->
                out.put(location, definitionsAfter(call, location, write, in)));
            return lattice.reachable(out);
        }

        Optional<Summary> summary(final MemberCall call) {
            return summaries.computeIfAbsent(call, this::build);
        }

        private Optional<Summary> build(final MemberCall call) {
            final Graph graph = caller.graph();
            if (call.access() != MemberAccessKind.DOT || !(call.receiver() instanceof Variable)
                || !(caller.singleTarget(call.receiver(), Relation.REFERS_TO) instanceof Declarator receiver)
                || caller.addressTaken().contains(receiver)
                || !(caller.objectClass(receiver, call) instanceof CppClass owner)
                || !(caller.singleTarget(call, Relation.CALLS) instanceof Function target)
                || target == caller.callable() || graph.parent(target).orElse(null) != owner
                || target.isVariadic() || CallableClauseProof.possibleVoidAlias(graph, target.parameters())
                || target.parameters().size() != call.arguments().size()
                || !call.arguments().stream().allMatch(Session::simpleArgument)) {
                return Optional.empty();
            }
            final var exits = LocalReachingDefinitions.targets(graph, target, Relation.HAS_EXIT);
            if (exits.size() != 1) {
                return Optional.empty();
            }
            final var fields = new HashMap<StorageLocation, Set<Node>>();
            for (final Node member : owner.members()) {
                if (member instanceof Declaration declaration && !declaration.isTypedef()) {
                    for (final Declarator field : declaration.declarators()) {
                        // This marker stands for the incoming definition set, not a write in the method.
                        if (!LocalReachingDefinitions.referenceDeclarator(graph, field)
                            && !LocalReachingDefinitions.arrayDeclarator(graph, field)) {
                            fields.put(new Field(receiver, field), Set.of(field));
                        }
                    }
                }
            }
            final var callee = new Binding(graph, target, receiver);
            final var solved = LocalReachingDefinitions.solve(callee, fields, null);
            final var exit = solved.inputAt(exits.getFirst());
            if (!exit.reachable() || solved.inputs().keySet().stream().anyMatch(point -> point instanceof Call || point instanceof AddressOf || LocalReachingDefinitions.referenceDeclarator(graph, point))) {
                return Optional.empty();
            }
            final var writes = new HashMap<Field, Write>();
            for (final StorageLocation location : fields.keySet()) {
                final Field field = (Field) location;
                final var defs = exit.definitionsAt(field);
                final var actual = new HashSet<Node>();
                for (final Node definition : defs) {
                    if (definition != field.declaration()) {
                        actual.add(definition);
                    }
                }
                if (!actual.isEmpty()) {
                    final var origins = new HashSet<Node>();
                    for (final Node write : actual) {
                        origins.addAll(origins(write, solved, callee, new HashSet<>()));
                    }
                    writes.put(field, new Write(defs.contains(field.declaration()), Set.copyOf(origins)));
                }
            }
            final var returns = new HashSet<Node>();
            for (final Node next : graph.incoming(exits.getFirst(), Relation.CFG_NEXT)) {
                if (next instanceof Return returned && solved.inputs().containsKey(returned)) {
                    returned.expression().ifPresent(value ->
                        returns.addAll(origins(value, solved, callee, new HashSet<>())));
                }
            }
            return Optional.of(new Summary(target, receiver, Map.copyOf(writes), Set.copyOf(returns)));
        }

        private static boolean simpleArgument(final Expression expression) {
            // Do not infer argument-side mutations from the state at the call instruction.
            return expression instanceof Variable || expression instanceof IntegerLiteral;
        }

        Invocation instantiate(final MemberCall call, final Summary summary, final State<StorageLocation, Node> in) {
            final var fieldsAfter = new HashMap<Field, Set<Node>>();
            in.definitions().forEach((location, defs) -> {
                if (location instanceof Field field && field.receiver() == summary.receiver()) {
                    fieldsAfter.put(field, defs);
                }
            });
            final var writeSources = new HashMap<Field, Set<Node>>();
            summary.writes().forEach((location, write) -> {
                fieldsAfter.put(location, definitionsAfter(call, location, write, in));
                writeSources.put(location, substitute(call, summary, write.origins(), in));
            });
            return new Invocation(fieldsAfter, writeSources, substitute(call, summary, summary.returns(), in));
        }

        private Set<Node> substitute(final MemberCall call, final Summary summary, final Set<Node> origins,
                                     final State<StorageLocation, Node> in) {
            final var result = new HashSet<Node>();
            for (final Node origin : origins) {
                final int position = summary.target().parameters().indexOf(origin);
                if (position >= 0) {
                    final Expression actual = call.arguments().get(position);
                    final StorageLocation slot = caller.location(actual);
                    // An addressed actual may have been modified through an unmodeled alias.
                    result.addAll(slot == null || caller.aliased(slot) ? Set.of(actual) : in.definitionsAt(slot));
                } else if (origin instanceof Declarator field
                    && caller.graph().parent(field).flatMap(caller.graph()::parent).orElse(null)
                        == caller.graph().parent(summary.target()).orElse(null)) {
                    result.addAll(in.definitionsAt(new Field(summary.receiver(), field)));
                } else {
                    result.add(origin);
                }
            }
            return result;
        }

        private static Set<Node> definitionsAfter(final MemberCall call, final Field field, final Write write,
                                                   final State<StorageLocation, Node> in) {
            final var definitions = new HashSet<Node>();
            if (write.preserves()) {
                definitions.addAll(in.definitionsAt(field));
            }
            definitions.add(call);
            return Set.copyOf(definitions);
        }
    }

    private static Set<Node> origins(final Node point,
                                     final ForwardDataFlow.Result<Node, State<StorageLocation, Node>> solved,
                                     final Binding binding, final Set<Node> path) {
        if (!path.add(point)) {
            return Set.of();
        }
        try {
            if (point instanceof AddressOf) {
                return Set.of(point);
            }
            if (point instanceof Variable || point instanceof MemberAccess) {
                final StorageLocation location = binding.location(point);
                if (location != null) {
                    final var result = new HashSet<Node>();
                    for (final Node prior : solved.inputAt(point).definitionsAt(location)) {
                        result.addAll(origins(prior, solved, binding, path));
                    }
                    return result;
                }
            }
            final List<Node> operands = operands(point);
            if (operands.isEmpty()) {
                return Set.of(point);
            }
            final var result = new HashSet<Node>();
            for (final Node operand : operands) {
                result.addAll(origins(operand, solved, binding, path));
            }
            return result;
        } finally {
            path.remove(point);
        }
    }

    private static List<Node> operands(final Node point) {
        return switch (point) {
            case Assignment assign -> List.of(assign.right());
            case AdditionAssignment assign -> List.of(assign.left(), assign.right());
            case PreIncrement inc -> List.of(inc.operand());
            case Declarator decl -> decl.initializer().stream().<Node>map(x -> x).toList();
            case Expression expr -> expr.type().children().stream()
                .flatMap(role -> expr.children(role.tag()).stream()).filter(Expression.class::isInstance).toList();
            default -> List.of();
        };
    }

    private record Write(boolean preserves, Set<Node> origins) {
    }

    private record Summary(Function target, Declarator receiver, Map<Field, Write> writes, Set<Node> returns) {
    }
}
