/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Optional;

/** Ordinary, position-sensitive lookup of named declaration base types. */
final class TypeNameLookup {

    private TypeNameLookup() { }

    static Optional<Node> target(final Graph graph, final Identifier use) {
        final var seen = Collections.newSetFromMap(new IdentityHashMap<Scope, Boolean>());
        for (Scope scope = graph.scope(use).orElse(null); scope != null && seen.add(scope);
            scope = enclosing(graph, scope)) {
            Node found = null;
            for (final var edge : graph.edges(scope)) {
                final Node candidate = edge.node();
                if (edge.relation() != Relation.DECLARES
                    || candidate.property(Properties.NAME).filter(use.name()::equals).isEmpty()) {
                    continue;
                }
                final var visibility = DeclarationVisibility.at(graph, candidate, use, false);
                if (visibility == DeclarationVisibility.UNKNOWN) return Optional.empty();
                if (visibility == DeclarationVisibility.LATER) continue;
                // A second occurrence may be an equivalent redeclaration, but
                // that reconciliation is a separate task, not a reason to guess.
                if (found != null) return Optional.empty();
                found = candidate;
            }
            if (found != null) {
                // The first matching scope wins even if the name denotes a value.
                return found instanceof CppClass || isAlias(graph, found) ? Optional.of(found) : Optional.empty();
            }
        }
        return Optional.empty();
    }

    static boolean isAlias(final Graph graph, final Node node) {
        return node instanceof Declarator && graph.parent(node).orElse(null) instanceof Declaration declaration
            && declaration.isTypedef();
    }

    private static Scope enclosing(final Graph graph, final Scope scope) {
        final var parents = graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.PARENT_SCOPE)
            .map(edge -> (Scope) edge.node()).toList();
        return parents.size() == 1 ? parents.getFirst() : null;
    }
}
