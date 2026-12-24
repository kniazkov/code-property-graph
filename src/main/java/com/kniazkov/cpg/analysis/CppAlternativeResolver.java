/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.While;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.CaseLabel;
import com.kniazkov.cpg.tree.DefaultLabel;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Commits the C++03 local declaration-or-product ambiguity before downstream passes run. */
public final class CppAlternativeResolver {

    private final Map<Node, Node> replacements = new IdentityHashMap<>();

    private CppAlternativeResolver() {
    }

    /** Resolves supported local alternatives on a prepared graph without running other passes. */
    public static Graph resolve(final Graph graph) {
        final var resolver = new CppAlternativeResolver();
        resolver.visitBodies(graph.root());
        if (resolver.replacements.isEmpty()) {
            return graph;
        }
        // Rebuild structural parents and discard analysis from the previous, speculative tree.
        return GraphTreeReplacer.replace(graph, resolver.replacements).orElseThrow();
    }

    private void visitBodies(final Node node) {
        switch (node) {
            case Function function -> function.bodyOptional().ifPresent(body -> body(body, function.parameters()));
            case Constructor ctor -> body(ctor.body(), ctor.parameters());
            case Statement statement -> visit(statement, new Scope(null));
            default -> node.type().children().forEach(role -> node.children(role.tag()).forEach(this::visitBodies));
        }
    }

    private void body(final Block body, final List<Parameter> parameters) {
        final var scope = new Scope(null);
        parameters.forEach(parameter -> parameter.name().ifPresent(name -> scope.names.put(name, NameKind.VALUE)));
        visit(body, scope);
    }

    private void visit(final Statement statement, final Scope scope) {
        switch (statement) {
            case Block block -> {
                final var local = new Scope(scope);
                // Update visibility only after visiting a statement, in written order.
                block.statements().forEach(child -> visit(child, local));
            }
            case Declaration declaration -> declare(declaration, scope, declaration.isTypedef()
                ? NameKind.TYPE : NameKind.VALUE);
            case AmbiguousStatement choice -> choose(choice, scope);
            case For loop -> {
                final var local = new Scope(scope);
                loop.initializer().ifPresent(initializer -> visit(initializer, local));
                loop.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                visit(loop.body(), new Scope(local));
            }
            case Switch branch -> {
                final var local = new Scope(scope);
                branch.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                visit(branch.body(), new Scope(local));
            }
            case CaseLabel label -> visit(label.body(), scope);
            case DefaultLabel label -> visit(label.body(), scope);
            case While loop -> {
                final var local = new Scope(scope);
                loop.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                visit(loop.body(), new Scope(local));
            }
            case If branch -> {
                final var local = new Scope(scope);
                branch.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                visit(branch.thenBranch(), new Scope(local));
                branch.elseBranch().ifPresent(other -> visit(other, new Scope(local)));
            }
            default -> {
                // No declarations escape other supported statements.
            }
        }
    }

    private void choose(final AmbiguousStatement choice, final Scope scope) {
        final Declaration declaration = choice.declaration();
        // Both candidates start with the same identifier; its spelling is the written type
        // in the declaration even if the expression has a trailing assignment or operator.
        switch (scope.lookup(declaration.typeName())) {
            case TYPE -> {
                // Classification is final. Type validation is not a reason to retry the expression.
                replacements.put(choice, declaration);
                visit(declaration, scope);
            }
            case VALUE -> replacements.put(choice, choice.expression());
            case UNKNOWN -> {
                // A possible declaration does not introduce a binding, but it can hide an outer one.
                declare(declaration, scope, NameKind.UNKNOWN);
            }
        }
    }

    private static void declare(final Declaration declaration, final Scope scope, final NameKind kind) {
        declaration.declarators().forEach(declarator -> scope.names.put(declarator.name(), kind));
    }

    private enum NameKind {
        TYPE, VALUE, UNKNOWN
    }

    private static final class Scope {

        private final Scope parent;
        private final Map<String, NameKind> names = new HashMap<>();

        Scope(final Scope parent) {
            this.parent = parent;
        }

        NameKind lookup(final String name) {
            for (Scope current = this; current != null; current = current.parent) {
                final NameKind kind = current.names.get(name);
                if (kind != null) {
                    return kind;
                }
            }
            return NameKind.UNKNOWN;
        }
    }
}
