/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;

/** Commits single, proved function-type alias declarations before the public analysis pipeline. */
public final class CppFunctionAliasClassifier {

    private static final Writer DISCARD = new Writer() {
        @Override
        public void addEdge(final Node source, final Node target, final Relation relation) { }

        @Override
        public <T> void addProperty(final Node node, final Property<T> key, final T value) { }
    };

    private CppFunctionAliasClassifier() { }

    /**
     * Use the same scopes, visibility, canonical alias comparison and target
     * data model as public analysis. The proof snapshot is private: no scope,
     * diagnostics or type facts from it survive syntax replacement.
     */
    public static Graph resolve(final Graph syntax, final ExecutorService workers) throws InterruptedException {
        final var declarations = syntax.treeNodes().stream().filter(Declaration.class::isInstance)
            .map(Declaration.class::cast).toList();
        // In this syntax profile every proved bare function alias ultimately
        // originates in a written functional typedef. Avoid extra passes on
        // the overwhelmingly common input that has no such declaration.
        if (declarations.stream().noneMatch(CppFunctionAliasClassifier::functionalTypedef)) return syntax;
        final var candidates = declarations.stream().filter(group -> candidate(syntax, group)).toList();
        if (candidates.isEmpty()) return syntax;
        final Graph indexed;
        try {
            final var scoped = GraphPassGroup.run(syntax, List.of(new ScopePass()), workers);
            indexed = GraphPassGroup.run(scoped, List.of(new DeclarationPass(false)), workers);
        } catch (final ExecutionException failure) {
            throw new IllegalStateException("Function alias declaration proof failed", failure.getCause());
        }
        final Map<Node, DeclarationTypePass.DeclaratorTypes> resolvers = new IdentityHashMap<>();
        final Map<Node, Node> replacements = new IdentityHashMap<>();
        for (final Declaration group : candidates) {
            final var item = group.declarators().getFirst();
            // Uncommitted alternatives never receive a declaration edge in
            // the active tree. Do not reclassify one by using a surrounding scope.
            if (indexed.incoming(item, Relation.DECLARES).size() != 1) continue;
            final var unit = unit(indexed, item);
            if (unit == null) continue;
            final var resolver = resolvers.computeIfAbsent(unit, owner -> {
                final var result = new DeclarationTypePass.DeclaratorTypes(indexed, DISCARD, new TypePool(), false);
                result.prepareAliases(owner);
                return result;
            });
            final var type = resolver.knownBase(group.typeIdentifier().orElseThrow());
            if (type == null || type.kind() != ComputedType.Kind.FUNCTION) continue;
            final NameOrder order = NameOrder.from(item);
            // The candidate is exactly one modifier-free name, so its
            // physical fragment is the written declarator token itself.
            final var name = new Identifier(item.fragment().orElse(null), item.name(),
                order.ordinal() == null ? NameOrder.ABSENT : new NameOrder(order.ordinal(), null));
            replacements.put(group, Function.aliasDeclaration(group.fragment().orElse(null),
                group.typeIdentifier().orElseThrow(), group.typeSpelling(), name, order,
                group.storageClass().orElse(null), group.property(Properties.DECL_SPECIFIER_SPELLING).orElse(null)));
        }
        if (replacements.isEmpty()) return syntax;
        return GraphTreeReplacer.replace(syntax, replacements).orElseThrow();
    }

    private static boolean functionalTypedef(final Declaration group) {
        return group.isTypedef() && group.declarators().stream().anyMatch(item ->
            !item.modifiers().isEmpty() && item.modifiers().getLast() instanceof FunctionSuffix);
    }

    private static boolean candidate(final Graph graph, final Declaration group) {
        if (group.isTypedef() || group.isConst() || group.isVolatile() || group.typeIdentifier().isEmpty()
            || group.initDeclarators().size() != 1 || group.declarators().size() != 1
            || !supportedContext(graph.parent(group).orElse(null), group.storageClass().orElse(null))) return false;
        final Declarator item = group.declarators().getFirst();
        // Mixed groups, grouped names, initialized syntax and unsupported
        // storage forms keep their original declaration/recovery boundary.
        return item.modifiers().isEmpty() && item.group().isEmpty() && item.initializer().isEmpty();
    }

    static boolean supportedContext(final Node owner, final StorageClass storage) {
        return switch (owner) {
            case TranslationUnit ignored -> storage == null || storage == StorageClass.EXTERN || storage == StorageClass.STATIC;
            case Block ignored -> storage == null || storage == StorageClass.EXTERN;
            case CppClass ignored -> storage == null || storage == StorageClass.STATIC;
            case null, default -> false;
        };
    }

    private static TranslationUnit unit(final Graph graph, final Node node) {
        for (Node current = node; current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof TranslationUnit unit) return unit;
        }
        return null;
    }
}
