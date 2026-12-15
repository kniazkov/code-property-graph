/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.UnorderedEvaluation;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reaching definitions of directly bound local variables and parameters, using existing CFG and name links.
 * Does not model memory aliases, call effects, field locations, or numeric values, and publishes no DFG edges.
 */
public final class LocalReachingDefinitions {

    private LocalReachingDefinitions() {
    }

    /**
     * Computes the possible definition sites reaching each reachable local read in one callable.
     * A plain assignment target is not a read; compound assignment and increment first read their target.
     * Parameter nodes are their entry definitions. A missing read and a reachable read without definitions
     * are distinguishable by map membership. Both the map and its sets are immutable.
     *
     * @param graph analyzed graph with CFG and REFERS_TO
     * @param callable a function or constructor definition
     * @return read occurrences mapped to the definitions that may reach them
     */
    public static Map<Variable, Set<Node>> reads(final Graph graph, final Node callable) {
        final var parameters = switch (callable) {
            case Function function -> function.parameters();
            case Constructor constructor -> constructor.parameters();
            default -> throw new IllegalArgumentException("Expected a function or constructor");
        };
        final var entry = targets(graph, callable, Relation.HAS_ENTRY);
        if (entry.isEmpty()) {
            return Map.of();
        }
        if (entry.size() != 1) {
            throw new IllegalArgumentException("Expected one CFG entry for the callable");
        }
        final var seeds = new HashMap<Node, Set<Node>>();
        for (final Parameter parameter : parameters) {
            if (parameter.name().isPresent()) {
                seeds.put(parameter, Set.of(parameter));
            }
        }
        final var binding = new Binding(graph, callable);
        final var lattice = new ReachingDefinitions<Node, Node>();
        final var flow = new OperandFlow(graph, entry.getFirst());
        final var solved = ForwardDataFlow.solve(lattice, Map.of(entry.getFirst(), lattice.reachable(seeds)),
            flow::successors, (point, in) -> binding.transfer(lattice, point, in));
        final var reads = new HashMap<Variable, Set<Node>>();
        solved.inputs().forEach((point, in) -> {
            if (point instanceof Variable variable && binding.isRead(variable)) {
                final Node location = binding.location(variable);
                if (location != null) {
                    reads.put(variable, in.definitionsAt(location));
                }
            }
        });
        return Map.copyOf(reads);
    }

    private static List<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(Edge::node).toList();
    }

    private record Binding(Graph graph, Node callable) {

        boolean isRead(final Variable variable) {
            return !(graph.parent(variable).orElse(null) instanceof Assignment assign && assign.left() == variable);
        }

        Node location(final Node target) {
            if (!(target instanceof Variable)) {
                return null;
            }
            final var bindings = targets(graph, target, Relation.REFERS_TO);
            if (bindings.size() != 1) {
                return null;
            }
            final Node bound = bindings.getFirst();
            return isLocal(bound) ? bound : null;
        }

        boolean isLocal(final Node node) {
            if (!(node instanceof Parameter || node instanceof Declarator)) {
                return false;
            }
            if (node instanceof Declarator && (!(graph.parent(node).orElse(null) instanceof Declaration group)
                || group.isTypedef())) {
                return false;
            }
            for (Node parent = graph.parent(node).orElse(null); parent != null;
                 parent = graph.parent(parent).orElse(null)) {
                if (parent == callable) {
                    return true;
                }
                // A member declaration or a different callable is not this callable's local storage.
                if (parent instanceof Function || parent instanceof Constructor || parent instanceof CppClass) {
                    return false;
                }
            }
            return false;
        }

        ReachingDefinitions.State<Node, Node> transfer(final ReachingDefinitions<Node, Node> lattice,
                                                        final Node point,
                                                        final ReachingDefinitions.State<Node, Node> in) {
            final Node written = switch (point) {
                case Declarator decl -> isLocal(decl) ? decl : null;
                case Assignment assign -> location(assign.left());
                case AdditionAssignment assign -> location(assign.left());
                case PreIncrement increment -> location(increment.operand());
                default -> null;
            };
            if (written == null) {
                return in;
            }
            final var after = new HashMap<>(in.definitions());
            if (point instanceof Declarator decl && decl.initializer().isEmpty()) {
                // Re-entering an uninitialized declaration starts a new lifetime, not a new definition.
                after.remove(written);
            } else {
                after.put(written, Set.of(point));
            }
            return lattice.reachable(after);
        }
    }

    /**
     * An analysis-only overapproximation of unordered operand regions. Each operand can see the incoming
     * state and effects of other operands. A group may also retain incoming definitions on its normal
     * continuation even if an operand must write; no execution order is added to the graph.
     */
    private static final class OperandFlow {

        private final Graph graph;
        private final Map<Node, List<Node>> additions = new HashMap<>();

        OperandFlow(final Graph graph, final Node entry) {
            this.graph = graph;
            final var work = new ArrayDeque<Node>();
            final var seen = new HashSet<Node>();
            work.add(entry);
            while (!work.isEmpty()) {
                final Node point = work.removeFirst();
                if (!seen.add(point)) {
                    continue;
                }
                work.addAll(CfgSuccessors.of(graph, point));
                if (point instanceof UnorderedEvaluation) {
                    final List<Node> members = targets(graph, point, Relation.CFG_EVALUATES);
                    additions.computeIfAbsent(point, ignored -> new ArrayList<>()).addAll(members);
                    work.addAll(members);
                    connectMemberTails(point, members);
                }
            }
        }

        private void connectMemberTails(final Node group, final List<Node> members) {
            final var pending = new ArrayDeque<>(members);
            final var seen = new HashSet<Node>();
            while (!pending.isEmpty()) {
                final Node point = pending.removeFirst();
                if (!seen.add(point)) {
                    continue;
                }
                final List<Node> next = CfgSuccessors.of(graph, point);
                if (next.isEmpty()) {
                    // Returning effects to the group models unknown order without permuting the operands.
                    additions.computeIfAbsent(point, ignored -> new ArrayList<>()).add(group);
                } else {
                    pending.addAll(next);
                }
            }
        }

        List<Node> successors(final Node point) {
            final var extra = additions.get(point);
            final var next = CfgSuccessors.of(graph, point);
            if (extra == null) {
                return next;
            }
            final var combined = new ArrayList<>(next);
            combined.addAll(extra);
            return combined;
        }
    }
}
