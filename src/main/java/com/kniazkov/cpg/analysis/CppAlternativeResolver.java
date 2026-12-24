/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.tree.AmbiguousCondition;
import com.kniazkov.cpg.tree.Expression;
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
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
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
            case TranslationUnit unit -> unit(unit);
            case Function function -> body(function, new Scope(null));
            case Constructor ctor -> body(ctor.body(), ctor.parameters(), new Scope(null));
            case CppClass clazz -> classBodies(clazz, new Scope(null));
            case Statement statement -> visit(statement, new Scope(null));
            default -> node.type().children().forEach(role -> node.children(role.tag()).forEach(this::visitBodies));
        }
    }

    private void unit(final TranslationUnit unit) {
        final var global = new Scope(null);
        // The parser retains the actual preprocessed interleaving, including
        // declarations emitted by an include. Never compare physical offsets
        // or seed from a different translation unit.
        for (final Node occurrence : unit.declarations()) {
            final Scope visible = unit.declarationSequenceKnown() ? global : new Scope(null);
            switch (occurrence) {
                case Declaration declaration -> declare(declaration, visible, declaration.isTypedef()
                    ? NameKind.TYPE : NameKind.VALUE);
                case Function function -> {
                    visible.declare(function.name(), NameKind.VALUE);
                    body(function, visible);
                }
                case CppClass clazz -> {
                    visible.declare(clazz.name(), NameKind.TYPE);
                    classBodies(clazz, visible);
                }
                default -> { }
            }
        }
    }

    private void classBodies(final CppClass clazz, final Scope enclosing) {
        final var scope = new Scope(enclosing);
        // Existing value lookup supports complete-class member visibility.
        // For a later type alias, that lookup is not yet established: stop
        // rather than guessing an outer meaning before the alias is reached.
        for (final Node member : clazz.members()) {
            switch (member) {
                case Declaration declaration -> {
                    if (declaration.isTypedef()) {
                        declaration.declarators().forEach(d -> scope.pendingTypes.add(d.name()));
                    } else {
                        declare(declaration, scope, NameKind.VALUE);
                    }
                }
                case Function method -> scope.declare(method.name(), NameKind.VALUE);
                case Constructor ctor -> scope.declare(ctor.name(), NameKind.UNKNOWN);
                default -> { }
            }
        }
        for (final Node member : clazz.members()) {
            switch (member) {
                case Declaration declaration when declaration.isTypedef() -> declare(declaration, scope, NameKind.TYPE);
                case Function method -> body(method, scope);
                case Constructor ctor -> body(ctor.body(), ctor.parameters(), scope);
                default -> { }
            }
        }
    }

    private void body(final Function function, final Scope enclosing) {
        function.bodyOptional().ifPresent(body -> body(body, function.parameters(), enclosing));
    }

    private void body(final Block body, final List<Parameter> parameters, final Scope enclosing) {
        final var scope = new Scope(enclosing);
        parameters.forEach(parameter -> parameter.name().ifPresent(name -> scope.declare(name, NameKind.VALUE)));
        // The outermost function body cannot legally redeclare a parameter.
        // They share the category inventory; an inner block still shadows it.
        body.statements().forEach(statement -> visit(statement, scope));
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
                final Node selected = select(loop.conditionAmbiguity().orElse(null), local);
                visit(loop.body(), new Scope(local));
                if (selected != null) {
                    final var initializer = rebuild(loop.initializer().orElse(null));
                    final var body = rebuild(loop.body());
                    final var range = loop.fragment().orElse(null);
                    final var step = loop.step().orElse(null);
                    replacements.put(loop, selected instanceof Declaration declaration
                        ? For.withDeclaration(range, initializer, declaration, step, body)
                        : new For(range, initializer, (Expression) selected, step, body));
                }
            }
            case Switch branch -> {
                final var local = new Scope(scope);
                branch.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                final Node selected = select(branch.conditionAmbiguity().orElse(null), local);
                visit(branch.body(), new Scope(local));
                if (selected != null) {
                    final var body = rebuild(branch.body());
                    final var range = branch.fragment().orElse(null);
                    replacements.put(branch, selected instanceof Declaration declaration
                        ? Switch.withDeclaration(range, declaration, body)
                        : new Switch(range, (Expression) selected, body));
                }
            }
            case CaseLabel label -> visit(label.body(), scope);
            case DefaultLabel label -> visit(label.body(), scope);
            case While loop -> {
                final var local = new Scope(scope);
                loop.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                final Node selected = select(loop.conditionAmbiguity().orElse(null), local);
                visit(loop.body(), new Scope(local));
                if (selected != null) {
                    final var body = rebuild(loop.body());
                    final var range = loop.fragment().orElse(null);
                    replacements.put(loop, selected instanceof Declaration declaration
                        ? While.withDeclaration(range, declaration, body)
                        : new While(range, (Expression) selected, body));
                }
            }
            case If branch -> {
                final var local = new Scope(scope);
                branch.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                final Node selected = select(branch.conditionAmbiguity().orElse(null), local);
                visit(branch.thenBranch(), new Scope(local));
                branch.elseBranch().ifPresent(other -> visit(other, new Scope(local)));
                if (selected != null) {
                    final var positive = rebuild(branch.thenBranch());
                    final var negative = rebuild(branch.elseBranch().orElse(null));
                    final var range = branch.fragment().orElse(null);
                    replacements.put(branch, selected instanceof Declaration declaration
                        ? If.withDeclaration(range, declaration, positive, negative)
                        : new If(range, (Expression) selected, positive, negative));
                }
            }
            default -> {
                // No declarations escape other supported statements.
            }
        }
    }

    private Node select(final AmbiguousCondition choice, final Scope scope) {
        if (choice == null) return null;
        final Declaration declaration = choice.declaration();
        return switch (scope.lookup(declaration.typeName())) {
            case TYPE -> {
                visit(declaration, scope);
                yield declaration;
            }
            case VALUE -> choice.expression();
            case UNKNOWN -> {
                // A possible condition-local name hides an outer category
                // only within the controlled region. It is not a declaration.
                declare(declaration, scope, NameKind.UNKNOWN);
                yield null;
            }
        };
    }

    private Statement rebuild(final Statement statement) {
        // A replacement of the owner skips its old descendants. Assemble all
        // already selected nested alternatives into the new owner first.
        return statement == null ? null : (Statement) NodeReplacer.replace(statement, replacements).orElseThrow();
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
        declaration.declarators().forEach(declarator -> scope.declare(declarator.name(), kind));
    }

    private enum NameKind {
        TYPE, VALUE, UNKNOWN
    }

    private static final class Scope {

        private final Scope parent;
        private final Map<String, NameKind> names = new HashMap<>();
        private final Set<String> pendingTypes = new HashSet<>();

        Scope(final Scope parent) {
            this.parent = parent;
        }

        void declare(final String name, final NameKind kind) {
            // Repeated names of one known syntactic category prove only the
            // category, never a unique binding or equivalent computed type.
            names.merge(name, kind, (old, next) -> old == next ? old : NameKind.UNKNOWN);
        }

        NameKind lookup(final String name) {
            for (Scope current = this; current != null; current = current.parent) {
                final NameKind kind = current.names.get(name);
                if (current.pendingTypes.contains(name) && kind != NameKind.TYPE) {
                    return NameKind.UNKNOWN;
                }
                if (kind != null) {
                    return kind;
                }
            }
            return NameKind.UNKNOWN;
        }
    }
}
