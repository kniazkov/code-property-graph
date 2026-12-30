/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DefaultArgumentHistory;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;

/** Structural declaration-context proof, independent of availability or call selection. */
final class DefaultNameContext {
    private DefaultNameContext() { }

    static boolean supported(final Graph graph, final Parameter parameter) {
        if (!(ParameterScopeRules.callableOwner(graph, parameter) instanceof Function function)
            || function.isMethodConst() || !function.parameters().contains(parameter)) return false;
        final Node parent = graph.parent(function).orElse(null);
        final boolean ordinary = switch (parent) {
            case TranslationUnit unit -> unit.declarationSequenceKnown() && unit.declarations().contains(function);
            case Block block -> function.bodyOptional().isEmpty() && block.statements().contains(function)
                && DefaultArgumentHistory.supportedBlock(graph, block);
            case null, default -> false;
        };
        if (!ordinary) return false;
        // Reject contradictory imported scope facts instead of exposing an outer name.
        final Scope local = uniqueScope(graph, function);
        final Scope outer = uniqueScope(graph, parent);
        return local != null && outer != null
            && graph.incoming(function, Relation.DECLARES).equals(Set.of(outer))
            && graph.edges(local).stream().filter(edge -> edge.relation() == Relation.PARENT_SCOPE)
                .map(edge -> edge.node()).toList().equals(List.of(outer));
    }

    private static Scope uniqueScope(final Graph graph, final Node owner) {
        final var targets = graph.edges(owner).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE)
            .map(edge -> edge.node()).toList();
        return targets.size() == 1 && targets.getFirst() instanceof Scope scope
            && graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(owner)) ? scope : null;
    }

    static boolean forbidden(final Graph graph, final Node declaration) {
        if (declaration instanceof Parameter) return true;
        if (!(declaration instanceof Declarator) || !(graph.parent(declaration).orElse(null) instanceof Declaration group)
            || group.isTypedef()) return false;
        // Local declarations, including static/extern spellings, do not
        // become global-name uses merely because their storage is nonlocal.
        for (Node parent = graph.parent(group).orElse(null); parent != null; parent = graph.parent(parent).orElse(null)) {
            if (parent instanceof Function) return true;
            if (parent instanceof TranslationUnit || parent instanceof CppClass) return false;
        }
        return false;
    }
}
