/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.DeclarationEntity;
import com.kniazkov.cpg.tree.Function;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Collapses only proven same-entity function occurrences in an already visible lookup result. */
final class EntityCallCandidates {
    private final Graph graph;
    private final Map<Function, Optional<DeclarationEntity>> membership = new IdentityHashMap<>();
    private final Map<DeclarationEntity, Boolean> validDefinitions = new IdentityHashMap<>();

    EntityCallCandidates(final Graph graph) {
        this.graph = graph;
    }

    List<Function> representatives(final List<Function> visible) {
        // Every group starts at its earliest visible occurrence. Ordinary
        // lookup retains declaration order and all original candidate edges.
        final Map<Object, List<Function>> groups = new LinkedHashMap<>();
        for (final Function candidate : visible) {
            final var entity = membership.computeIfAbsent(candidate, graph::declarationEntity).orElse(null);
            if (entity == null) {
                if (graph.edges(candidate).stream().anyMatch(edge -> edge.relation() == Relation.HAS_ENTITY)) {
                    // An inconsistent membership is not a different overload;
                    // no selection may be based on it.
                    return List.of();
                }
                // No entity proof: retain the old exact occurrence-level
                // candidate, including unproved competitors and member forms.
                groups.computeIfAbsent(candidate, ignored -> new ArrayList<>()).add(candidate);
                continue;
            }
            if (entity.kind() != DeclarationEntity.Kind.FUNCTION
                || !validDefinitions.computeIfAbsent(entity, this::definitionsAgree)) return List.of();
            groups.computeIfAbsent(entity, ignored -> new ArrayList<>()).add(candidate);
        }
        final var representatives = new ArrayList<Function>();
        for (final var entry : groups.entrySet()) {
            final var group = entry.getValue();
            if (!(entry.getKey() instanceof DeclarationEntity)) {
                representatives.addAll(group);
                continue;
            }
            // Only the visible part participates. A definition later in the
            // same translation unit cannot provide a call body to an earlier
            // occurrence. A globally nonunique definition must not be
            // mistaken for a uniquely visible body when several are visible.
            final var definitions = group.stream().filter(function ->
                graph.declarationKind(function).orElse(null) == DeclarationKind.DEFINITION).toList();
            if (definitions.size() > 1) {
                // Preserve the competing occurrences: an exact match remains
                // ambiguous, while a proved incompatible overload is ignored
                // by the existing type/arity comparison.
                representatives.addAll(group);
            } else {
                representatives.add(definitions.isEmpty() ? group.getFirst() : definitions.getFirst());
            }
        }
        return List.copyOf(representatives);
    }

    private boolean definitionsAgree(final DeclarationEntity entity) {
        final var definitions = graph.entityOccurrences(entity).stream()
            .filter(node -> graph.declarationKind(node).orElse(null) == DeclarationKind.DEFINITION).toList();
        final long edges = graph.edges(entity).stream().filter(edge -> edge.relation() == Relation.ENTITY_DEFINITION).count();
        // The accepted entity schema either proves its global unique actual
        // definition, or publishes no definition edge. Imported contradictory
        // or incomplete definition facts must not become a call target/body.
        return definitions.size() == 1 ? edges == 1
            && graph.entityDefinition(entity).orElse(null) == definitions.getFirst() : edges == 0;
    }
}
