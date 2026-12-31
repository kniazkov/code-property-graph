/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.DefaultArgumentHistory;
import com.kniazkov.cpg.graph.DefaultArguments;
import com.kniazkov.cpg.graph.EffectiveArgumentPlan;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Pure ordinary-call evidence. No selection or application is published by this class. */
final class EffectiveCallProof {
    private final Graph graph;
    private final CalledNameLookup lexical;
    private final DefaultConversionProof defaults;
    private final Map<Node, DefaultArgumentHistory.Index> histories = new IdentityHashMap<>();
    private final Map<Function, DefaultArgumentHistory.Result> prefixes = new IdentityHashMap<>();
    private final Map<NamedCall, Optional<CallLookupResult>> lookups = new IdentityHashMap<>();

    EffectiveCallProof(final Graph graph) {
        this.graph = graph;
        this.lexical = new CalledNameLookup(graph);
        this.defaults = new DefaultConversionProof(graph);
    }

    /**
     * Reconfirm the lexical lookup rather than relying on a plausible
     * imported candidate list. The graph plan shares its structural proof
     * with the persisted projection; the language layer adds name binding
     * and the already-supported narrow conversion rules.
     */
    EffectiveArgumentPlan inspect(final NamedCall call,
                                 final java.util.function.Function<Expression, ComputedType> typed) {
        final var recorded = graph.callLookup(call).orElse(null);
        final var fresh = fresh(call);
        final boolean affected = writtenDefaults(recorded) || writtenDefaults(fresh);
        final var unknown = EffectiveArgumentPlan.unproven(affected);
        if (recorded == null || fresh == null || !recorded.equals(fresh)
            || recorded.status() != CallLookupResult.Status.FOUND
            || DefaultNameContext.writtenOwner(graph, call) != null
            || graph.edges(call).stream().anyMatch(edge -> edge.relation() == Relation.REFERS_TO)
            // Never use an incomplete prior claim as grounds to replace it.
            || graph.hasEffectiveArgumentFacts(call) && graph.effectiveArguments(call).isEmpty()) return unknown;
        final var plan = graph.planEffectiveArguments(call, typed);
        if (plan.status() != EffectiveArguments.Status.COMPLETE) return unknown;
        for (final var slot : plan.slots()) {
            // Structural class-type identity alone does not prove by-value
            // copy construction. Leave ordinary non-default selection intact.
            if (plan.affected() && slot.type().kind() == ComputedType.Kind.CLASS) return unknown;
            if (slot instanceof EffectiveArgumentPlan.Defaulted value
                && !defaults.provesEffectiveType(value.parameter(), value.source(), value.type(),
                    value.conversion().isPresent())) return unknown;
        }
        return plan;
    }

    /** A default-aware ordinary lookup must be both visible and freshly confirmed. */
    record LookupContext(boolean affected, boolean ordinary, boolean consistent) { }

    LookupContext context(final NamedCall call) {
        final var recorded = graph.callLookup(call).orElse(null);
        final var actual = fresh(call);
        final var candidates = candidates(recorded);
        final var visible = candidates(actual);
        final boolean ordinary = (!candidates.isEmpty() || !visible.isEmpty())
            && candidates.stream().allMatch(this::ordinary) && visible.stream().allMatch(this::ordinary);
        return new LookupContext(writtenDefaults(recorded) || writtenDefaults(actual), ordinary,
            recorded != null && recorded.equals(actual) && recorded.status() == CallLookupResult.Status.FOUND);
    }

    /**
     * A distinct longer candidate with potentially available defaults may
     * compete with the existing exact written-arity result. This is not a
     * ranking algorithm: a different argument type is not proof that a
     * default-bearing candidate is nonviable under all C++03 conversions.
     */
    boolean competingDefaultRisk(final NamedCall call, final Function selected) {
        if (!ordinary(selected) || DefaultNameContext.writtenOwner(graph, call) != null) return false;
        final var recorded = graph.callLookup(call).orElse(null);
        final var fresh = fresh(call);
        // Even a well-shaped but incomplete imported lookup must not hide an
        // actual competing default. Check both visible lists when they differ.
        return risk(call.arguments().size(), selected, candidates(recorded))
            || (recorded == null || !recorded.equals(fresh))
                && risk(call.arguments().size(), selected, candidates(fresh));
    }

    private boolean risk(final int written, final Function selected, final List<Function> visible) {
        for (final Function candidate : visible) {
            if (candidate == selected || !ordinary(candidate)
                || graph.parent(candidate).orElse(null) != graph.parent(selected).orElse(null)) continue;
            final int arity = graph.functionType(candidate).flatMap(graph::functionSignature)
                .map(signature -> signature.parameters().size()).orElse(candidate.parameters().size());
            if (arity <= written) continue;
            // A later occurrence is not in this visible list. An inherited
            // default may belong to an earlier occurrence in the same region.
            final boolean possible = visible.stream().anyMatch(other -> writesDefault(other)
                && maybeSameGroup(candidate, other));
            if (!possible) continue;
            final var prefix = prefixes.computeIfAbsent(candidate, this::inspectPrefix);
            if (prefix == null || prefix.status() != DefaultArguments.Status.COMPLETE) return true;
            boolean fills = true;
            for (int position = written; position < arity; position++) {
                final int slot = position;
                if (prefix.slots().stream().noneMatch(value -> value.position() == slot)) {
                    fills = false;
                    break;
                }
            }
            if (fills) return true;
        }
        return false;
    }

    private DefaultArgumentHistory.Result inspectPrefix(final Function function) {
        final var region = graph.parent(function).orElse(null);
        final var history = histories.computeIfAbsent(region, node -> switch (node) {
            case TranslationUnit unit -> DefaultArgumentHistory.prepare(graph, unit);
            case Block block -> DefaultArgumentHistory.prepare(graph, block);
            case null, default -> null;
        });
        if (history == null) return null;
        final var prefix = history.inspect(function);
        // A contradictory availability claim cannot prove that a competitor
        // lacks defaults. Treat that prefix as unknown instead.
        if (graph.hasDefaultArgumentFacts(function)) {
            final var claimed = graph.defaultArguments(function).orElse(null);
            if (claimed == null || claimed.status() != prefix.status()
                || !claimed.slots().equals(prefix.slots())) return null;
        }
        return prefix;
    }

    private boolean maybeSameGroup(final Function first, final Function second) {
        if (graph.parent(first).orElse(null) != graph.parent(second).orElse(null)) return false;
        final var a = graph.functionType(first).orElse(null);
        final var b = graph.functionType(second).orElse(null);
        if (a == null || b == null || a == b) return true;
        final var firstSignature = graph.functionSignature(a).orElse(null);
        final var secondSignature = graph.functionSignature(b).orElse(null);
        // Return-only conflicts are not distinct overloads. An incomplete
        // signature cannot eliminate an inherited default from consideration.
        return firstSignature == null || secondSignature == null
            || firstSignature.parameters().equals(secondSignature.parameters());
    }

    private boolean ordinary(final Function function) {
        final var parent = graph.parent(function).orElse(null);
        return !function.isMethodConst() && (parent instanceof TranslationUnit || parent instanceof Block);
    }

    private CallLookupResult fresh(final NamedCall call) {
        return lookups.computeIfAbsent(call, occurrence -> {
            try {
                return Optional.of(lexical.find(occurrence));
            } catch (final IllegalStateException malformedScope) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    private static List<Function> candidates(final CallLookupResult lookup) {
        return lookup == null ? List.of() : lookup.candidates();
    }

    private static boolean writtenDefaults(final CallLookupResult lookup) {
        return candidates(lookup).stream().anyMatch(EffectiveCallProof::writesDefault);
    }

    private static boolean writesDefault(final Function function) {
        return function.parameters().stream().anyMatch(parameter -> parameter.defaultArgument().isPresent());
    }
    boolean ordinaryOccurrence(final NamedCall call) {
        for (Node current = call; current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof SyntaxError || current instanceof AlternativeNode || current instanceof Parameter
                || current instanceof CppClass || current instanceof Constructor || current instanceof MemberInitializer
                || current instanceof ArraySpecifier) return false;
            if (current instanceof TranslationUnit) return true;
        }
        return false;
    }

    /** Recheck every prior slot and actual execution/type claim before a consumer uses it. */
    List<EffectiveArguments.Defaulted> actualApplications(final NamedCall call) {
        if (!ordinaryOccurrence(call)) return List.of();
        final var context = context(call);
        if (!context.affected() || !context.ordinary() || !context.consistent()) return List.of();
        final var plan = inspect(call, expression -> InitializerConversionPass.knownType(graph, expression));
        final Function target = plan.target().orElse(null);
        if (plan.status() != EffectiveArguments.Status.COMPLETE || target == null) return List.of();
        final var result = InitializerConversionPass.knownType(graph, target);
        if (result == null || result.qualifiers() != com.kniazkov.cpg.tree.CvQualifiers.NONE
            || result.kind() == ComputedType.Kind.CLASS || result.kind() == ComputedType.Kind.FUNCTION
            || result.kind() == ComputedType.Kind.REFERENCE
            || graph.edges(target).stream().anyMatch(edge -> edge.relation() == Relation.HAS_FUNCTION_TYPE)
                && graph.functionType(target).isEmpty()
            || !existingMatches(call, plan, result)) return List.of();
        return graph.effectiveArguments(call).orElseThrow().slots().stream()
            .filter(EffectiveArguments.Defaulted.class::isInstance)
            .map(EffectiveArguments.Defaulted.class::cast).toList();
    }

    boolean existingMatches(final NamedCall call, final EffectiveArgumentPlan plan, final ComputedType result) {
        final var recorded = graph.effectiveArguments(call).orElse(null);
        final var target = plan.target().orElseThrow();
        // A prepared application without actual execution is not authority to
        // invent a CALLS edge on reanalysis. Reuse only proved existing calls.
        if (recorded == null || recorded.status() != EffectiveArguments.Status.COMPLETE
            || recorded.target().orElse(null) != target || recorded.slots().size() != plan.slots().size()
            || !targets(call, Relation.CALLS).equals(List.of(target))
            || !targets(call, Relation.HAS_TYPE).equals(List.of(result))) return false;
        for (int index = 0; index < plan.slots().size(); index++) {
            final var expected = plan.slots().get(index);
            final var actual = recorded.slots().get(index);
            if (actual.position() != expected.position() || actual.source() != expected.source()
                || actual.type() != expected.type()) return false;
            if (expected instanceof EffectiveArgumentPlan.Written) {
                if (!(actual instanceof EffectiveArguments.Written)) return false;
            } else if (!(expected instanceof EffectiveArgumentPlan.Defaulted value)
                || !(actual instanceof EffectiveArguments.Defaulted applied)
                || applied.parameter() != value.parameter() || !applied.conversion().equals(value.conversion())) return false;
        }
        return true;
    }

    private List<Node> targets(final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }
}
