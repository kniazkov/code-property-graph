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
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.ErrorLocation;
import com.kniazkov.cpg.tree.RejectedAliasHeader;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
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
        final var rejected = syntax.treeNodes().stream().filter(SyntaxError.class::isInstance)
            .map(SyntaxError.class::cast).filter(error -> error.rejectedHeader().isPresent()
                && supportedContext(syntax.parent(error).orElse(null), null)).toList();
        if (candidates.isEmpty() && rejected.isEmpty()) return syntax;
        final Graph indexed;
        try {
            final var scoped = GraphPassGroup.run(syntax, List.of(new ScopePass()), workers);
            final var ordinary = GraphPassGroup.run(scoped, List.of(new DeclarationPass(false)), workers);
            // The private classifier must not mistake an introduced class
            // for a callable alias. The final graph is still rebuilt from syntax.
            indexed = ClassOccurrenceReplay.hasPotential(ordinary)
                ? GraphPassGroup.run(ordinary,List.of(new IntroducedClassDeclarationPass(false)),workers) : ordinary;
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
            final var resolver = resolver(indexed, resolvers, unit);
            final var type = resolver.knownBase(group.typeIdentifier().orElseThrow());
            if (type == null || type.kind() != ComputedType.Kind.FUNCTION) continue;
            if (item.initializer().isPresent()) {
                // A function type cannot be initialized as an object. Do not
                // leave an invented object declaration or executable initializer.
                final var initial = item.initializer().orElseThrow();
                if (!completeInitializer(initial)) continue;
                replacements.put(group, rejected(group, syntax.parent(group).orElse(null),
                    DiagnosticCodes.FUNCTION_ALIAS_INITIALIZER, List.of(group.namedType().orElseThrow(), item.name()),
                    new ErrorLocation(initial.fragment().orElseThrow()), null));
                continue;
            }
            final NameOrder order = NameOrder.from(item);
            // The candidate is exactly one modifier-free name, so its
            // physical fragment is the written declarator token itself.
            final var name = new Identifier(item.fragment().orElse(null), item.name(),
                order.ordinal() == null ? NameOrder.ABSENT : new NameOrder(order.ordinal(), null));
            replacements.put(group, Function.aliasDeclaration(group.fragment().orElse(null),
                group.typeIdentifier().orElseThrow(), group.typeSpelling(), name, order,
                group.storageClass().orElse(null), group.property(Properties.DECL_SPECIFIER_SPELLING).orElse(null)));
        }
        for (final SyntaxError error : rejected) {
            final var header = error.rejectedHeader().orElseThrow();
            final var unit = unit(indexed, error);
            if (unit == null) continue;
            final var resolver = resolver(indexed, resolvers, unit);
            final var type = resolver.knownBase(header.typeIdentifier());
            if (type == null || type.kind() != ComputedType.Kind.FUNCTION) continue;
            replacements.put(error, rejected(error, syntax.parent(error).orElse(null),
                DiagnosticCodes.FUNCTION_ALIAS_DEFINITION, List.of(header.typeIdentifier().name(), header.name().name()),
                new ErrorLocation(header.body()), header));
        }
        if (replacements.isEmpty()) return syntax;
        return GraphTreeReplacer.replace(syntax, replacements).orElseThrow();
    }

    private static DeclarationTypePass.DeclaratorTypes resolver(final Graph indexed,
            final Map<Node, DeclarationTypePass.DeclaratorTypes> resolvers, final TranslationUnit unit) {
        return resolvers.computeIfAbsent(unit, owner -> {
            final var result = new DeclarationTypePass.DeclaratorTypes(indexed, DISCARD, new TypePool(), false);
            result.prepareAliases(owner);
            return result;
        });
    }

    /** Existing syntax errors and unresolved alternatives must not be erased by a type-level rejection. */
    private static boolean completeInitializer(final Node initializer) {
        if (initializer.fragment().isEmpty()) return false;
        final var pending = new ArrayDeque<Node>();
        pending.push(initializer);
        while (!pending.isEmpty()) {
            final var node = pending.pop();
            if (node instanceof SyntaxError || node instanceof AlternativeNode) return false;
            node.type().children().forEach(role -> node.children(role.tag()).forEach(pending::push));
        }
        return true;
    }

    private static SyntaxError rejected(final Node original, final Node owner, final String code,
                                        final List<String> arguments, final ErrorLocation location,
                                        final RejectedAliasHeader header) {
        final var fragment = original.fragment().orElse(null);
        return owner instanceof Block ? new ErrorStatement(fragment, code, arguments, location, header)
            : new ErrorDeclaration(fragment, code, arguments, location, header);
    }

    private static boolean functionalTypedef(final Declaration group) {
        return group.isTypedef() && group.declarators().stream().anyMatch(item ->
            !item.modifiers().isEmpty() && item.modifiers().getLast() instanceof FunctionSuffix);
    }

    private static boolean candidate(final Graph graph, final Declaration group) {
        if (group.elaboratedClassKey().isPresent() || group.isTypedef() || group.isConst() || group.isVolatile()
            || group.typeIdentifier().isEmpty()
            || group.initDeclarators().size() != 1 || group.declarators().size() != 1
            || !supportedContext(graph.parent(group).orElse(null), group.storageClass().orElse(null))) return false;
        final Declarator item = group.declarators().getFirst();
        // Mixed groups, grouped names and unsupported storage forms keep
        // their original declaration/recovery boundary. Only a bare alias
        // can denote a function; pointer/object initializers stay ordinary.
        return item.modifiers().isEmpty() && item.group().isEmpty();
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
