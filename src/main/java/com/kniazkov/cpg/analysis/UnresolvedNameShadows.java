/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** A possible declaration can hide a name without being a committed binding. */
final class UnresolvedNameShadows {
    private final Graph graph;
    private final Map<Scope, Map<String, List<Declarator>>> possible = new IdentityHashMap<>();

    UnresolvedNameShadows(final Graph graph) {
        this.graph = graph;
        for (final Node node : graph.treeNodes()) {
            if (node instanceof AmbiguousStatement choice) {
                graph.scope(choice).ifPresent(scope -> {
                    final var names = possible.computeIfAbsent(scope, unused -> new HashMap<>());
                    for (final Declarator declarator : choice.declaration().declarators()) {
                        names.computeIfAbsent(declarator.name(), unused -> new ArrayList<>()).add(declarator);
                    }
                });
            }
        }
    }

    boolean blocks(final Scope scope, final String name, final Node use) {
        // Keep possible declarations outside the actual DECLARES index.
        // A candidate whose position cannot be compared also cannot prove
        // that the outer name is visible at this occurrence.
        return possible.getOrDefault(scope, Map.of()).getOrDefault(name, List.of()).stream()
            .anyMatch(candidate -> DeclarationVisibility.at(graph, candidate, use, use instanceof Variable)
                != DeclarationVisibility.LATER);
    }
}
