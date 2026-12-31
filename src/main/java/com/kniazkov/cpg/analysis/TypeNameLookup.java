/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.IdentityHashMap;
import java.util.Optional;

/** Ordinary, position-sensitive lookup of named declaration base types. */
final class TypeNameLookup {

    private TypeNameLookup() { }

    static Optional<Node> target(final Graph graph, final Identifier use,
                                 final Function<List<Declarator>, Optional<Declarator>> equivalentAliases,
                                 final UnresolvedNameShadows shadows) {
        final var key = elaboratedKey(graph, use);
        if (key.isEmpty()) return ordinaryTarget(graph, use, equivalentAliases, shadows);
        if (!ordinaryElaboratedContext(graph, use)) return Optional.empty();
        return ordinaryTarget(graph, use, ignored -> Optional.empty(), shadows).filter(CppClass.class::isInstance).map(CppClass.class::cast)
            .filter(clazz -> ClassNameIndex.valid(graph, clazz) && agrees(key.orElseThrow(), clazz))
            .map(node -> (Node) node);
    }

    /** A mismatch exists only after proving a real ordinary visible class candidate. */
    static Optional<CppClass> incompatibleElaboratedClass(final Graph graph, final Identifier use,
                                                            final UnresolvedNameShadows shadows) {
        final var key = elaboratedKey(graph, use);
        if (key.isEmpty() || !ordinaryElaboratedContext(graph, use)) return Optional.empty();
        return ordinaryTarget(graph, use, ignored -> Optional.empty(), shadows)
            .filter(CppClass.class::isInstance).map(CppClass.class::cast)
            .filter(clazz -> ClassNameIndex.valid(graph, clazz) && !agrees(key.orElseThrow(), clazz));
    }

    static Optional<String> elaboratedKey(final Graph graph, final Identifier use) {
        return graph.parent(use).filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .filter(group -> group.typeIdentifier().orElse(null) == use).flatMap(Declaration::elaboratedClassKey);
    }

    private static boolean ordinaryElaboratedContext(final Graph graph, final Identifier use) {
        final Node owner = graph.parent(use).flatMap(graph::parent).orElse(null);
        return owner instanceof TranslationUnit || owner instanceof Block;
    }

    private static boolean agrees(final String key, final CppClass actual) {
        return "union".equals(key) == (actual.key() == CppClass.Key.UNION);
    }

    private static Optional<Node> ordinaryTarget(final Graph graph, final Identifier use,
                                 final Function<List<Declarator>, Optional<Declarator>> equivalentAliases,
                                 final UnresolvedNameShadows shadows) {
        final var seen = Collections.newSetFromMap(new IdentityHashMap<Scope, Boolean>());
        for (Scope scope = graph.scope(use).orElse(null); scope != null && seen.add(scope);
            scope = enclosing(graph, scope)) {
            if (shadows.blocks(scope, use.name(), use)) return Optional.empty();
            final var found = new ArrayList<Node>();
            for (final var edge : graph.edges(scope)) {
                final Node candidate = edge.node();
                if (edge.relation() != Relation.DECLARES
                    || candidate.property(Properties.NAME).filter(use.name()::equals).isEmpty()) {
                    continue;
                }
                final var visibility = DeclarationVisibility.at(graph, candidate, use, false);
                if (visibility == DeclarationVisibility.UNKNOWN) return Optional.empty();
                if (visibility == DeclarationVisibility.LATER) continue;
                found.add(candidate);
            }
            if (!found.isEmpty()) {
                // The first matching scope wins even if the name denotes a value.
                if (found.stream().allMatch(CppClass.class::isInstance)) {
                    return ClassNameIndex.target(graph, scope, found, use);
                }
                if (found.size() == 1) {
                    final Node only = found.getFirst();
                    return isAlias(graph, only) ? Optional.of(only) : Optional.empty();
                }
                // Repeated typedef names are permitted outside class scope only
                // when their actual canonical types are proved equivalent.
                if (!classScope(graph, scope) && found.stream().allMatch(candidate -> isAlias(graph, candidate))) {
                    return equivalentAliases.apply(found.stream().map(Declarator.class::cast).toList()).map(node -> (Node) node);
                }
                return Optional.empty();
            }
            // An actual injected name is found in its own class scope,
            // before an unrelated enclosing ordinary declaration can hide it.
            if (elaboratedKey(graph, use).isEmpty() && graph.incoming(scope, Relation.HAS_SCOPE).stream().anyMatch(owner ->
                owner instanceof CppClass clazz && clazz.name().equals(use.name()))) {
                final var injected = ClassNameIndex.injectedClassName(graph, scope, use);
                if (injected.isPresent()) return injected.map(node -> (Node) node);
            }
        }
        return Optional.empty();
    }

    static boolean isAlias(final Graph graph, final Node node) {
        return node instanceof Declarator && graph.parent(node).orElse(null) instanceof Declaration declaration
            && declaration.isTypedef();
    }

    static boolean classScope(final Graph graph, final Scope scope) {
        return graph.incoming(scope, Relation.HAS_SCOPE).stream().anyMatch(CppClass.class::isInstance);
    }

    private static Scope enclosing(final Graph graph, final Scope scope) {
        final var parents = graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.PARENT_SCOPE)
            .map(edge -> (Scope) edge.node()).toList();
        return parents.size() == 1 ? parents.getFirst() : null;
    }
}
