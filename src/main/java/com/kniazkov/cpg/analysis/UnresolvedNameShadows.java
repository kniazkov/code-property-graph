/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.AmbiguousCondition;
import com.kniazkov.cpg.tree.AmbiguousParameter;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.While;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppAnonymousUnion;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A possible declaration can hide a name without being a committed binding. */
final class UnresolvedNameShadows {
    private final Graph graph;
    private ClassOccurrenceReplay occurrences;
    private final Map<Scope, Map<String, List<Node>>> possible = new IdentityHashMap<>();

    private final Map<Scope, List<ConditionShadow>> conditions = new IdentityHashMap<>();
    private final Map<TranslationUnit, Map<String, List<ElaboratedHeaderWitness.Marked>>> markedHeaders = new IdentityHashMap<>();
    private final Map<Identifier, Optional<ElaboratedHeaderWitness.Site>> headerSites = new IdentityHashMap<>();

    UnresolvedNameShadows(final Graph graph) {
        this.graph = graph;
        for (final Node node : graph.treeNodes()) {
            if (node instanceof Function function && graph.parent(function).orElse(null) instanceof TranslationUnit unit) {
                for (final var mark : ElaboratedHeaderWitness.marked(function)) {
                    markedHeaders.computeIfAbsent(unit,unused -> new HashMap<>())
                        .computeIfAbsent(mark.token().name(),unused -> new ArrayList<>()).add(mark);
                }
            }
            if (node instanceof AmbiguousParameter choice) {
                graph.scope(choice).ifPresent(scope -> possible.computeIfAbsent(scope, unused -> new HashMap<>())
                    .computeIfAbsent(choice.ambiguousName(), unused -> new ArrayList<>()).add(choice.nameAlternative()));
            } else if (node instanceof AmbiguousStatement choice) {
                graph.scope(choice).ifPresent(scope -> {
                    final var names = possible.computeIfAbsent(scope, unused -> new HashMap<>());
                    if (choice.declarationAlternative() instanceof Declaration declaration) {
                        for (final Declarator declarator : declaration.declarators()) {
                            names.computeIfAbsent(declarator.name(), unused -> new ArrayList<>()).add(declarator);
                        }
                    } else if (choice.declarationAlternative() instanceof Function function) {
                        names.computeIfAbsent(function.name(), unused -> new ArrayList<>()).add(function);
                    }
                });
            } else if (node instanceof CppAnonymousUnion union) {
                // Member injection is not modeled. Block guesses of an outer
                // binding after the written member, but never create an alias
                // or DECLARES edge in the enclosing scope.
                graph.parent(union).flatMap(graph::scope).ifPresent(scope -> {
                    final var names = possible.computeIfAbsent(scope, unused -> new HashMap<>());
                    for (final Node member : union.members()) {
                        if (member instanceof Declaration declaration) {
                            for (final Declarator item : declaration.declarators()) {
                                names.computeIfAbsent(item.name(), unused -> new ArrayList<>()).add(item);
                            }
                        }
                    }
                });
            } else if (node instanceof AmbiguousCondition choice) {
                graph.parent(choice).ifPresent(owner -> indexCondition(owner, choice));
            }
        }
    }

    private void indexCondition(final Node owner, final AmbiguousCondition choice) {
        final Declarator candidate = choice.declaration().declarators().getFirst();
        final var shadow = new ConditionShadow(owner, candidate);
        graph.scope(owner).ifPresent(scope -> add(scope, shadow));
        // No speculative condition scope is created. At an outermost body
        // block, a same-name declaration could also be an illegal redeclaration.
        // A real deeper nested scope is still allowed to shadow.
        final List<Statement> bodies = switch (owner) {
            case If branch -> java.util.stream.Stream.concat(java.util.stream.Stream.of(branch.thenBranch()),
                branch.elseBranch().stream()).toList();
            case For loop -> List.of(loop.body());
            case While loop -> List.of(loop.body());
            case Switch selection -> List.of(selection.body());
            default -> List.of();
        };
        for (final Statement body : bodies) {
            if (body instanceof Block || body instanceof Declaration) {
                graph.scope(body).ifPresent(scope -> add(scope, shadow));
            }
        }
    }

    private void add(final Scope scope, final ConditionShadow shadow) {
        final var entries = conditions.computeIfAbsent(scope, unused -> new ArrayList<>());
        if (!entries.contains(shadow)) entries.add(shadow);
    }

    private boolean inside(final Node use, final Node owner) {
        for (Node current = use; current != null; current = graph.parent(current).orElse(null)) {
            if (current == owner) return true;
        }
        return false;
    }

    private record ConditionShadow(Node owner, Declarator candidate) { }

    List<ElaboratedHeaderWitness.Marked> markedHeaders(final TranslationUnit unit, final String name) {
        return markedHeaders.getOrDefault(unit,Map.of()).getOrDefault(name,List.of());
    }

    ElaboratedHeaderWitness.Site headerSite(final Identifier token) {
        return headerSites.computeIfAbsent(token,key -> Optional.ofNullable(ElaboratedHeaderWitness.actual(graph,key))).orElse(null);
    }

    ClassOccurrenceReplay occurrences() {
        if (occurrences == null) occurrences = new ClassOccurrenceReplay(graph, this);
        return occurrences;
    }

    boolean blocks(final Scope scope, final String name, final Node use) {
        if (graph.blocksDeferredInlineName(scope,name,use)) return true;
        // Keep possible declarations outside the actual DECLARES index.
        // A candidate whose position cannot be compared also cannot prove
        // that the outer name is visible at this occurrence.
        if (possible.getOrDefault(scope, Map.of()).getOrDefault(name, List.of()).stream()
            .anyMatch(candidate -> DeclarationVisibility.at(graph, candidate, use, use instanceof Variable)
                != DeclarationVisibility.LATER)) return true;
        // The potential condition name cannot affect the earlier initializer,
        // another controlled statement, or a use after this owner.
        return conditions.getOrDefault(scope, List.of()).stream().anyMatch(shadow ->
            shadow.candidate().name().equals(name) && inside(use, shadow.owner())
                && DeclarationVisibility.at(graph, shadow.candidate(), use, use instanceof Variable) != DeclarationVisibility.LATER);
    }
}
