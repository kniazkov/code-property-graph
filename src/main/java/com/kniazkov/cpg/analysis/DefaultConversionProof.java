/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DefaultArgumentHistory;
import com.kniazkov.cpg.graph.DefaultArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;

/** Declaration-point validity and existing expression proof required for a written default conversion. */
final class DefaultConversionProof {
    private final Graph graph;
    private final Map<Node, DefaultArgumentHistory.Index> histories = new IdentityHashMap<>();
    private final Map<Function, DefaultArgumentHistory.Result> declarations = new IdentityHashMap<>();
    private ExactCallResolver calls;
    private NameLookupPass.Lookup names;

    DefaultConversionProof(final Graph graph) {
        this.graph = graph;
    }

    boolean proved(final Parameter parameter, final Expression source) {
        if (!DefaultNameContext.supported(graph, parameter)
            || graph.parent(source).orElse(null) != parameter
            || parameter.defaultArgument().orElse(null) != source
            || graph.edges(parameter).stream().anyMatch(edge -> edge.relation() == Relation.HAS_CONVERSION)) {
            return false; // Retain even contradictory imported application facts; never append a replacement.
        }
        final var target = InitializerConversionPass.knownType(graph, parameter);
        final var original = InitializerConversionPass.knownType(graph, source);
        if (target == null || original == null || target.qualifiers() != CvQualifiers.NONE
            || original.qualifiers() != CvQualifiers.NONE
            || graph.parameterWrittenType(parameter).orElse(null) != target) return false;
        // Avoid declaration history work for identity and unsupported conversions.
        final boolean scalar = InitializerConversionPass.intToDouble(target, original);
        final boolean address = AddressCompatibility.address(source) && target.kind() == Kind.POINTER
            && original.kind() == Kind.POINTER;
        if (!scalar && !address) return false;
        return provesSource(parameter, source);
    }

    /** The same declaration-context proof is required for an identity default. */
    boolean provesSource(final Parameter parameter, final Expression source) {
        if (!DefaultNameContext.supported(graph, parameter)
            || graph.parent(source).orElse(null) != parameter
            || parameter.defaultArgument().orElse(null) != source) return false;
        final Node owner = ParameterScopeRules.callableOwner(graph, parameter);
        if (!(owner instanceof Function function)) return false;
        final var history = declarations.computeIfAbsent(function, this::inspect);
        // Reuse the pure prefix proof, not the optional availability product.
        // A duplicate, gap or unproved header cannot validate this application.
        if (history == null || history.status() != DefaultArguments.Status.COMPLETE
            || history.slots().stream().noneMatch(slot -> slot.parameter() == parameter)) return false;
        return DefaultNameContext.cleanExpression(graph, source) && provedNamesAndCalls(source, parameter);
    }

    /**
     * Reconfirm the kind of a previously recorded conversion. Shape, unique
     * owner, source and range are checked by the graph-side effective plan.
     * This does not record a conversion or reinterpret arbitrary type edges.
     */
    boolean provesEffectiveType(final Parameter parameter, final Expression source,
                                final ComputedType target, final boolean converted) {
        final var original = InitializerConversionPass.knownType(graph, source);
        if (original == null || InitializerConversionPass.knownType(graph, parameter) != target
            || graph.parameterWrittenType(parameter).orElse(null) != target
            || original.qualifiers() != CvQualifiers.NONE || target.qualifiers() != CvQualifiers.NONE
            || !provesSource(parameter, source)) return false;
        if (!converted) return target == original;
        return InitializerConversionPass.intToDouble(target, original)
            || AddressCompatibility.address(source) && AddressCompatibility.compare(graph, target, original,
                type -> AddressCompatibility.related(graph, type, Relation.TYPE_ELEMENT),
                type -> AddressCompatibility.unqualified(graph, type)) == AddressCompatibility.Result.ADD_CV;
    }

    private DefaultArgumentHistory.Result inspect(final Function function) {
        final Node region = graph.parent(function).orElse(null);
        final var index = histories.computeIfAbsent(region, node -> switch (node) {
            case TranslationUnit unit -> DefaultArgumentHistory.prepare(graph, unit);
            case Block block -> DefaultArgumentHistory.prepare(graph, block);
            case null, default -> null;
        });
        return index == null ? null : index.inspect(function);
    }

    private boolean provedNamesAndCalls(final Expression source, final Parameter owner) {
        final var pending = new ArrayDeque<Node>();
        pending.push(source);
        while (!pending.isEmpty()) {
            final Node occurrence = pending.pop();
            if (occurrence instanceof Call call && (!(call instanceof NamedCall named) || !provedCall(named, owner))) {
                return false;
            }
            if (occurrence instanceof Variable variable) {
                if (names == null) names = new NameLookupPass.Lookup(graph);
                final Node declaration = ExactCallResolver.singleTarget(graph, variable, Relation.REFERS_TO);
                if (declaration == null || names.defaultVariable(variable).orElse(null) != declaration) return false;
            }
            for (final var role : occurrence.type().children()) {
                for (final Node child : occurrence.children(role.tag())) pending.push(child);
            }
        }
        return true;
    }

    private boolean provedCall(final NamedCall call, final Parameter owner) {
        if (!DefaultNameContext.supportedCall(graph, call, owner)) return false;
        final Node target = ExactCallResolver.singleTarget(graph, call, Relation.DEFAULT_CALL_TARGET);
        if (!(target instanceof Function function)
            || graph.edges(call).stream().anyMatch(edge -> edge.relation() == Relation.CALLS)) return false;
        if (calls == null) calls = new ExactCallResolver(graph, true);
        // A persisted call result by itself cannot stand in for the exact
        // declaration-context target and its visible canonical signature.
        final var type = InitializerConversionPass.knownType(graph, call);
        return type != null && type == InitializerConversionPass.knownType(graph, function)
            && calls.resolveDefault(call, expression -> InitializerConversionPass.knownType(graph, expression))
                .orElse(null) == function;
    }
}
