/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.EffectiveArgumentPlan;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.DefaultApplication;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;

/** Selects proved effective arguments during ordinary expression typing. */
final class EffectiveCallSelection {
    private final Graph graph;
    private final Writer writer;
    private final EffectiveCallProof proof;

    EffectiveCallSelection(final Graph graph, final Writer writer) {
        this.graph = graph;
        this.writer = writer;
        this.proof = new EffectiveCallProof(graph);
    }

    /**
     * Returns a target for the existing CALLS/type publication stage. Only
     * default-bearing ordinary calls participate; unrelated explicit calls
     * keep their existing selection. An application never becomes an AST child.
     */
    Function select(final NamedCall call, final Function legacy,
                    final java.util.function.Function<Expression, ComputedType> typed,
                    final java.util.function.Function<Function, ComputedType> resultType) {
        if (!ordinaryOccurrence(call)) return legacy;
        final var context = proof.context(call);
        if (!context.affected() || !context.ordinary()) return legacy;
        // Do not use an inconsistent imported lookup to create or repair any
        // application or target. The prior graph itself remains unchanged.
        if (!context.consistent()) return null;
        final var plan = proof.inspect(call, typed);
        final boolean risky = legacy != null && proof.competingDefaultRisk(call, legacy);
        final Function proposed = plan.target().orElse(null);
        final ComputedType canonicalResult = proposed == null ? null : resultType.apply(proposed);
        final boolean complete = !risky && plan.status() == EffectiveArguments.Status.COMPLETE
            && proposed != null
            && (call.arguments().size() < plan.slots().size() || legacy == proposed)
            && canonicalResult != null && canonicalResult.kind() != ComputedType.Kind.CLASS
            && compatibleResult(call, canonicalResult);
        if (graph.hasEffectiveArgumentFacts(call)) {
            // Imported status is not a mutable cache. Reanalysis may reuse a
            // complete matching invocation, never append a second application.
            return complete && existingMatches(call, plan, canonicalResult) ? proposed : null;
        }
        // Contradictory stored execution/type claims are not a reason to
        // append another target or repair an imported graph.
        final var recorded = targets(call, Relation.CALLS);
        final Function candidate = complete ? proposed : risky ? null : legacy;
        if (!recorded.isEmpty() && (candidate == null || !recorded.equals(List.of(candidate)))
            || !compatibleResult(call, candidate == null ? null : resultType.apply(candidate))) return null;
        if (complete) {
            publish(call, plan);
            return proposed;
        }
        writer.addProperty(call, Properties.EFFECTIVE_ARGUMENT_STATUS, EffectiveArguments.Status.UNPROVEN.name());
        writer.addProperty(call, Properties.EFFECTIVE_ARGUMENT_COUNT, 0);
        // An affected but unproved effective list does not invalidate the old
        // explicit target unless a competing default-bearing overload may win.
        return risky ? null : legacy;
    }

    private boolean ordinaryOccurrence(final NamedCall call) {
        for (Node current = call; current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof SyntaxError || current instanceof AlternativeNode || current instanceof Parameter
                || current instanceof CppClass || current instanceof Constructor || current instanceof MemberInitializer
                || current instanceof ArraySpecifier) return false;
            if (current instanceof TranslationUnit) return true;
        }
        return false;
    }

    /** Recheck every prior slot and actual execution/type claim before a CFG consumer uses it. */
    List<EffectiveArguments.Defaulted> validatedApplications(final NamedCall call) {
        if (!ordinaryOccurrence(call)
            || !graph.incoming(call, Relation.CFG_DEFAULT_CALL).isEmpty()) return List.of();
        final var context = proof.context(call);
        if (!context.affected() || !context.ordinary() || !context.consistent()) return List.of();
        final var plan = proof.inspect(call, expression -> InitializerConversionPass.knownType(graph, expression));
        final Function target = plan.target().orElse(null);
        if (plan.status() != EffectiveArguments.Status.COMPLETE || target == null) return List.of();
        final var result = InitializerConversionPass.knownType(graph, target);
        if (result == null || result.qualifiers() != com.kniazkov.cpg.tree.CvQualifiers.NONE
            || result.kind() == ComputedType.Kind.CLASS || result.kind() == ComputedType.Kind.FUNCTION
            || result.kind() == ComputedType.Kind.REFERENCE
            || graph.edges(target).stream().anyMatch(edge -> edge.relation() == Relation.HAS_FUNCTION_TYPE)
                && graph.functionType(target).isEmpty()
            || !existingMatches(call, plan, result)) return List.of();
        final var applications = graph.effectiveArguments(call).orElseThrow().slots().stream()
            .filter(EffectiveArguments.Defaulted.class::isInstance)
            .map(EffectiveArguments.Defaulted.class::cast).toList();
        return applications.stream().anyMatch(slot ->
            !graph.incoming(slot.application(), Relation.CFG_DEFAULT_APPLICATION).isEmpty()) ? List.of() : applications;
    }

    private boolean compatibleResult(final NamedCall call, final ComputedType result) {
        final var recorded = targets(call, Relation.HAS_TYPE);
        return recorded.isEmpty() || result != null && recorded.equals(List.of(result));
    }

    private boolean existingMatches(final NamedCall call, final EffectiveArgumentPlan plan, final ComputedType result) {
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

    private void publish(final NamedCall call, final EffectiveArgumentPlan plan) {
        writer.addProperty(call, Properties.EFFECTIVE_ARGUMENT_STATUS, EffectiveArguments.Status.COMPLETE.name());
        writer.addProperty(call, Properties.EFFECTIVE_ARGUMENT_COUNT, plan.slots().size());
        writer.addEdge(call, plan.target().orElseThrow(), Relation.EFFECTIVE_TARGET);
        for (final var slot : plan.slots()) {
            if (slot instanceof EffectiveArgumentPlan.Defaulted value) {
                // Each call/position owns a new detached identity. The
                // declaration's written expression and range remain shared.
                final var application = new DefaultApplication(value.source().fragment().orElse(null), value.position());
                writer.addEdge(call, application, Relation.HAS_DEFAULT_APPLICATION);
                writer.addEdge(application, value.parameter(), Relation.APPLICATION_PARAMETER);
                writer.addEdge(application, value.source(), Relation.APPLICATION_EXPRESSION);
                writer.addEdge(application, value.type(), Relation.HAS_TYPE);
                // inspect() already proved the unique declaration conversion, including
                // source, range, owner and narrow language rule. Reference that proof;
                // never manufacture another conversion or copy the written expression.
                value.conversion().ifPresent(conversion ->
                    writer.addEdge(application, conversion, Relation.APPLICATION_CONVERSION));
            }
        }
    }

    private List<Node> targets(final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }
}
