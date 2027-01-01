/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Readback validation for the new ordinary mixed class/function bucket.
 * Only the immutable syntax potential is retained, never a persisted lookup
 * result or a mutable replay context. Each affected query proves its prefix.
 */
public final class MixedClassCallValidation {
    private final Graph graph;
    private final MixedClassHiding.Potential potential;

    public MixedClassCallValidation(final Graph graph) {
        this.graph=graph;
        potential=new MixedClassHiding.Potential(graph);
    }

    /**
     * Empty means the historical no-mixed validator remains applicable.
     * A present result verifies or rejects the complete list independently
     * of the call's recorded status, candidate count and candidate edges.
     */
    public Optional<Boolean> validate(final NamedCall call, final Scope chosen, final List<Function> candidates) {
        final var possibleOwners=new ArrayList<Node>();
        boolean reached=false;
        final Node chosenOwner=ClassNameIndex.scopeSyntax(graph,chosen);
        // Use real syntax ancestry, so even an omitted DECLARES or a malformed
        // scope owner cannot erase a lexical mixed-name possibility. Do not
        // inspect an outer scope beyond the selected, actual nearest owner.
        for (Node node=call; node!=null; node=graph.parent(node).orElse(null)) {
            if (potential.contains(node,call.name())) possibleOwners.add(node);
            if (node==chosenOwner && ScopePass.opensScope(graph,node)) {
                reached=true;
                break;
            }
            if (node instanceof TranslationUnit) break;
        }
        if (possibleOwners.isEmpty()) return Optional.empty();
        try {
            final var shadows=new UnresolvedNameShadows(graph);
            if (possibleOwners.stream().noneMatch(owner -> potential.atOwner(owner,call.name(),call,shadows)))
                return Optional.empty();
            if (!reached) return Optional.of(false);
            // Read the actual declaration index, not the candidate relation.
            // The shared proof then reconciles it with every closer syntax frame.
            final var visible=new ArrayList<Node>();
            final var replay=shadows.occurrences();
            for (final var edge : graph.edges(chosen)) {
                final Node node=edge.node();
                if (edge.relation()!=Relation.DECLARES || node.property(Properties.NAME).filter(call.name()::equals).isEmpty()
                    || node instanceof Identifier && !replay.accepted(node)) continue;
                final var at=DeclarationVisibility.at(graph,node,call,false);
                if (at==DeclarationVisibility.UNKNOWN) return Optional.of(false);
                if (at==DeclarationVisibility.VISIBLE) visible.add(node);
            }
            final var actual=MixedClassHiding.prove(graph,chosen,call,call.name(),visible,shadows);
            return Optional.of(actual.filter(bucket -> bucket.nonTypes().size()==candidates.size()
                && bucket.nonTypes().stream().allMatch(Function.class::isInstance)
                && bucket.nonTypes().containsAll(candidates)).isPresent());
        } catch (final IllegalStateException malformed) {
            return Optional.of(false);
        }
    }
}
