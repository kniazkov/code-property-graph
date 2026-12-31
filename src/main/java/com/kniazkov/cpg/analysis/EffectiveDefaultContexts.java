/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.DefaultApplication;
import com.kniazkov.cpg.tree.DefaultEvaluation;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionEntry;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.UnorderedEvaluation;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Read-only validation of existing call-specific default CFG and argument evidence. */
public final class EffectiveDefaultContexts {
    private static final Set<Relation> TRANSITIONS =
        Set.of(Relation.CFG_NEXT, Relation.CFG_TRUE, Relation.CFG_FALSE, Relation.CFG_EVALUATES);

    private final Graph graph;
    private final EffectiveCallProof proof;
    private final Map<NamedCall, Optional<EffectiveArguments>> validated = new IdentityHashMap<>();
    private final Map<Function, Set<Node>> reachable = new IdentityHashMap<>();

    public EffectiveDefaultContexts(final Graph graph) {
        this.graph = Objects.requireNonNull(graph);
        this.proof = new EffectiveCallProof(graph);
    }

    /** Only the actual reachable call and target with its own unique body entry can establish this boundary. */
    public Optional<EffectiveArguments> inspect(final Function caller, final NamedCall call) {
        if (owner(call) != caller) return Optional.empty();
        return validated.computeIfAbsent(call, occurrence -> validate(caller, occurrence));
    }

    /** A detached application is a value source only when the complete contextual boundary is proved. */
    public boolean contains(final DefaultApplication application) {
        final var callers = graph.incoming(application, Relation.HAS_DEFAULT_APPLICATION);
        if (callers.size() != 1 || !(callers.iterator().next() instanceof NamedCall call)) return false;
        final var caller = owner(call);
        return caller != null && inspect(caller, call).stream().flatMap(value -> value.slots().stream())
            .anyMatch(slot -> slot instanceof EffectiveArguments.Defaulted value && value.application() == application);
    }

    private Optional<EffectiveArguments> validate(final Function caller, final NamedCall call) {
        final var points = reachable.computeIfAbsent(caller, this::points);
        if (!points.contains(call)) return Optional.empty();
        final var applications = proof.actualApplications(call);
        if (applications.isEmpty()) return Optional.empty();
        final var plan = graph.effectiveArguments(call).orElseThrow();
        final var target = plan.target().orElseThrow();
        // Never borrow a body from a declaration entity, or substitute into direct recursion.
        if (target == caller || !hasEntry(target) || target.isVariadic()
            || CallableClauseProof.possibleVoidAlias(graph, target.parameters())
            || target.parameters().size() != plan.slots().size()) return Optional.empty();
        final boolean single = applications.size() == 1 && call.arguments().isEmpty();
        final var occurrences = new HashSet<Node>();
        Node group = null;
        for (final var slot : applications) {
            final var owners = graph.incoming(slot.application(), Relation.CFG_DEFAULT_APPLICATION);
            if (owners.size() != 1 || !(owners.iterator().next() instanceof DefaultEvaluation occurrence)
                || !points.contains(occurrence) || graph.treeNodes().contains(occurrence)
                || !occurrences.add(occurrence) || !matches(occurrence, call, slot, single)) return Optional.empty();
            if (!single) {
                final var groups = graph.incoming(occurrence, Relation.CFG_EVALUATES);
                if (groups.size() != 1 || !(groups.iterator().next() instanceof UnorderedEvaluation candidate)
                    || !points.contains(candidate) || graph.treeNodes().contains(candidate)
                    || group != null && group != candidate) return Optional.empty();
                group = candidate;
            }
            // An occurrence must belong to this caller, not an unrelated imported CFG.
            for (final Relation relation : Relation.values()) {
                final var incoming = graph.incoming(occurrence, relation);
                if (!incoming.isEmpty() && (!TRANSITIONS.contains(relation)
                    || !points.containsAll(incoming) || incoming.stream().anyMatch(node -> pointOwner(node) != caller)
                    || !single && relation != Relation.CFG_EVALUATES)) {
                    return Optional.empty();
                }
            }
        }
        if (!graph.incoming(call, Relation.CFG_DEFAULT_CALL).equals(occurrences)) return Optional.empty();
        if (single) {
            final Node occurrence = occurrences.iterator().next();
            // A call with no written operands has precisely its proved contextual predecessor.
            if (!graph.incoming(call, Relation.CFG_NEXT).equals(Set.of(occurrence))
                || !graph.incoming(call, Relation.CFG_TRUE).isEmpty()
                || !graph.incoming(call, Relation.CFG_FALSE).isEmpty()
                || !graph.incoming(call, Relation.CFG_EVALUATES).isEmpty()) return Optional.empty();
        } else if (!groupMatches(group, caller, call, occurrences, points)) return Optional.empty();
        return Optional.of(plan);
    }

    private boolean matches(final DefaultEvaluation occurrence, final NamedCall call,
                            final EffectiveArguments.Defaulted slot, final boolean single) {
        if (!sameRange(occurrence, slot.source())
            || !targets(occurrence, Relation.CFG_DEFAULT_ORIGIN).equals(List.of(slot.source()))
            || !targets(occurrence, Relation.CFG_DEFAULT_CALL).equals(List.of(call))
            || !targets(occurrence, Relation.CFG_DEFAULT_APPLICATION).equals(List.of(slot.application()))
            || !targets(occurrence, Relation.CFG_DEFAULT_CALL_TARGET).equals(slot.source() instanceof NamedCall named
                ? targets(named, Relation.DEFAULT_CALL_TARGET) : List.of())
            || !targets(occurrence, Relation.CFG_NEXT).equals(single ? List.of(call) : List.of())) return false;
        // Provenance is not execution or a data-flow edge; no other outgoing claim belongs here.
        return graph.edges(occurrence).stream().allMatch(edge -> switch (edge.relation()) {
            case CFG_DEFAULT_ORIGIN, CFG_DEFAULT_CALL, CFG_DEFAULT_APPLICATION, CFG_DEFAULT_CALL_TARGET, CFG_NEXT -> true;
            default -> false;
        });
    }

    private boolean groupMatches(final Node group, final Function caller, final NamedCall call, final Set<Node> occurrences,
                                 final Set<Node> points) {
        if (group == null || !graph.incoming(call, Relation.CFG_NEXT).equals(Set.of(group))
            || !graph.incoming(call, Relation.CFG_TRUE).isEmpty() || !graph.incoming(call, Relation.CFG_FALSE).isEmpty()
            || !graph.incoming(call, Relation.CFG_EVALUATES).isEmpty()
            || !targets(group, Relation.CFG_NEXT).equals(List.of(call))) return false;
        for (final Relation relation : Relation.values()) {
            final var incoming = graph.incoming(group, relation);
            if (!incoming.isEmpty() && (!TRANSITIONS.contains(relation)
                || !points.containsAll(incoming) || incoming.stream().anyMatch(node -> pointOwner(node) != caller))) return false;
        }
        final var members = targets(group, Relation.CFG_EVALUATES);
        if (members.size() != occurrences.size() + call.arguments().size()
            || !members.containsAll(occurrences)
            || graph.edges(group).stream().anyMatch(edge ->
                edge.relation() != Relation.CFG_NEXT && edge.relation() != Relation.CFG_EVALUATES)) return false;
        final var written = new HashSet<Expression>();
        for (final Node member : members) {
            if (occurrences.contains(member)) continue;
            if (!points.contains(member)) return false;
            // Each written operand region retains its own entry, including a nested call's
            // context; require one uniquely identifiable operand rather than assuming order.
            final var matches = call.arguments().stream().filter(arg -> regionEntry(member, arg)).toList();
            if (matches.size() != 1 || !written.add(matches.getFirst())) return false;
        }
        return written.size() == call.arguments().size();
    }

    private boolean regionEntry(final Node start, final Expression argument) {
        final var seen = new HashSet<Node>();
        final var pending = new ArrayDeque<Node>();
        pending.add(start);
        boolean found = false;
        while (!pending.isEmpty()) {
            final Node point = pending.removeFirst();
            if (!seen.add(point)) continue;
            if (point == argument) {
                found = true;
                continue;
            }
            final Node syntax;
            if (point instanceof DefaultEvaluation) {
                final var calls = targets(point, Relation.CFG_DEFAULT_CALL);
                syntax = calls.size() == 1 ? calls.getFirst() : null;
            } else if (point instanceof UnorderedEvaluation) {
                final var continuation = targets(point, Relation.CFG_NEXT);
                syntax = continuation.size() == 1 ? continuation.getFirst() : null;
            } else {
                syntax = point;
            }
            if (!descendant(syntax, argument)) return false;
            for (final var edge : graph.edges(point)) {
                if (TRANSITIONS.contains(edge.relation())) pending.add(edge.node());
            }
        }
        return found;
    }

    private boolean descendant(final Node node, final Node ancestor) {
        for (Node current = node; current != null; current = graph.parent(current).orElse(null)) {
            if (current == ancestor) return true;
        }
        return false;
    }

    private Function pointOwner(final Node point) {
        if (point instanceof FunctionEntry) {
            final var owners = graph.incoming(point, Relation.HAS_ENTRY);
            return owners.size() == 1 && owners.iterator().next() instanceof Function function ? function : null;
        }
        if (point instanceof DefaultEvaluation || point instanceof UnorderedEvaluation) {
            final var related = targets(point, point instanceof DefaultEvaluation ? Relation.CFG_DEFAULT_CALL : Relation.CFG_NEXT);
            return related.size() == 1 ? owner(related.getFirst()) : null;
        }
        return owner(point);
    }

    private Function owner(final Node call) {
        for (Node current = call; current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof Function function) return function;
        }
        return null;
    }

    private boolean hasEntry(final Function function) {
        final var entries = targets(function, Relation.HAS_ENTRY);
        return function.bodyOptional().isPresent() && entries.size() == 1
            && entries.getFirst() instanceof FunctionEntry
            && graph.incoming(entries.getFirst(), Relation.HAS_ENTRY).equals(Set.of(function));
    }

    private Set<Node> points(final Function function) {
        if (!hasEntry(function)) return Set.of();
        final var seen = new HashSet<Node>();
        final var pending = new ArrayDeque<>(targets(function, Relation.HAS_ENTRY));
        while (!pending.isEmpty()) {
            final Node point = pending.removeFirst();
            if (seen.add(point)) {
                for (final var edge : graph.edges(point)) {
                    if (TRANSITIONS.contains(edge.relation())) pending.add(edge.node());
                }
            }
        }
        return Set.copyOf(seen);
    }

    private static boolean sameRange(final Node a, final Node b) {
        final var first = a.fragment().orElse(null);
        final var second = b.fragment().orElse(null);
        return first == null ? second == null : second != null
            && Objects.equals(first.source().name(), second.source().name())
            && first.begin().equals(second.begin()) && first.end().equals(second.end());
    }

    private List<Node> targets(final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }
}
