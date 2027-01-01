/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.CallLookupResult.Status;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;

/** Lexical called-name lookup only; argument and callable types are deliberately irrelevant. */
final class CalledNameLookup {
    private final Graph graph;
    private final UnresolvedNameShadows shadows;
    private final MixedClassHiding.Potential mixed;

    CalledNameLookup(final Graph graph) {
        this.graph = graph;
        this.shadows = new UnresolvedNameShadows(graph);
        this.mixed = new MixedClassHiding.Potential(graph);
    }

    CallLookupResult find(final NamedCall call) {
        final var seen = Collections.newSetFromMap(new IdentityHashMap<Scope, Boolean>());
        Scope scope = graph.scope(call).orElse(null);
        if (scope == null) return stopped(Status.UNPROVEN, null);
        while (seen.add(scope)) {
            // An unresolved declaration alternative can hide an outer callable,
            // but cannot itself prove an ordinary lookup result.
            if (shadows.blocks(scope, call.name(), call) || shadows.occurrences().visible(scope, call.name(), call, null) == null) return stopped(Status.UNPROVEN, scope);
            final var candidates = new ArrayList<Function>();
            final var visible = new ArrayList<Node>();
            final boolean classScope = graph.incoming(scope, Relation.HAS_SCOPE).stream()
                .anyMatch(CppClass.class::isInstance);
            boolean hidden = false;
            boolean unknown = false;
            for (final var edge : graph.edges(scope)) {
                if (edge.relation() != Relation.DECLARES
                    || edge.node() instanceof com.kniazkov.cpg.tree.Identifier && !shadows.occurrences().accepted(edge.node())
                    || edge.node().property(Properties.NAME).filter(call.name()::equals).isEmpty()) continue;
                if (!classScope) {
                    final var visibility = DeclarationVisibility.at(graph, edge.node(), call, false);
                    if (visibility == DeclarationVisibility.UNKNOWN) {
                        unknown = true;
                        continue;
                    }
                    if (visibility == DeclarationVisibility.LATER) continue;
                }
                visible.add(edge.node());
                if (!(edge.node() instanceof Function function)) {
                    hidden = true;
                    continue;
                }
                if (ParameterScopeRules.redeclaresParameter(graph, function)) {
                    unknown = true;
                    continue;
                }
                candidates.add(function);
            }
            // A partially known bucket never leaks a candidate. If both a
            // nonfunction and an unknown entry occur, proof is incomplete.
            if (unknown) return stopped(Status.UNPROVEN, scope);
            final var replay=shadows.occurrences();
            if (!classScope && hidden && !candidates.isEmpty() && visible.stream().allMatch(node ->
                node instanceof Function || node instanceof CppClass || replay.accepted(node))) {
                // Remove only a compatible, independently verified hidden
                // class. All ordinary function occurrences still compete.
                final var proof=MixedClassHiding.prove(graph,scope,call,call.name(),visible,shadows);
                if (proof.isEmpty() || proof.orElseThrow().nonTypes().size()!=candidates.size()
                    || !proof.orElseThrow().nonTypes().containsAll(candidates)) return stopped(Status.UNPROVEN,scope);
                hidden=false;
            } else if (!MixedClassHiding.possible(visible,replay) && mixed.at(scope,call.name(),call,shadows)) {
                // An omitted actual mixed declaration cannot leave a
                // fabricated single visible callable or reveal an outer one.
                return stopped(Status.UNPROVEN,scope);
            }
            if (hidden) return stopped(Status.HIDDEN, scope);
            if (!candidates.isEmpty()) {
                return new CallLookupResult(Status.FOUND, Optional.of(scope),
                    CallLookupResult.orderedOccurrences(graph, candidates));
            }
            final var parents = graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.PARENT_SCOPE).toList();
            if (parents.isEmpty()) return stopped(Status.NOT_FOUND, null);
            if (parents.size() != 1 || !(parents.getFirst().node() instanceof Scope parent)) {
                return stopped(Status.UNPROVEN, scope);
            }
            scope = parent;
        }
        return stopped(Status.UNPROVEN, scope);
    }

    private static CallLookupResult stopped(final Status status, final Scope scope) {
        return new CallLookupResult(status, Optional.ofNullable(scope), List.of());
    }
}
