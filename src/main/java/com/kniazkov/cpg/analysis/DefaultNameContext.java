/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DefaultArgumentHistory;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.SyntaxError;
import java.util.ArrayDeque;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;

/** Structural declaration-context proof, independent of availability or call selection. */
final class DefaultNameContext {
    private DefaultNameContext() { }

    /** The actual written default ancestor, even at unsupported placement. */
    static Parameter writtenOwner(final Graph graph, final Node expression) {
        for (Node child = expression, parent = graph.parent(child).orElse(null); parent != null;
             child = parent, parent = graph.parent(child).orElse(null)) {
            if (parent instanceof Parameter parameter && parameter.defaultArgument().orElse(null) == child) return parameter;
        }
        return null;
    }

    private static boolean ordinarySyntax(final Graph graph, final Parameter parameter) {
        if (!(ParameterScopeRules.callableOwner(graph, parameter) instanceof Function function)
            || function.isMethodConst() || !function.parameters().contains(parameter)) return false;
        final Node parent = graph.parent(function).orElse(null);
        if (parent instanceof TranslationUnit unit) {
            return unit.declarationSequenceKnown() && unit.declarations().contains(function);
        }
        if (!(parent instanceof Block block) || function.bodyOptional().isPresent()
            || !block.statements().contains(function)) return false;
        // Before lexical passes run, only committed explicit block syntax
        // within a direct ordinary function body can request the dependency.
        Node child = function;
        for (Node ancestor = block; ancestor != null; child = ancestor, ancestor = graph.parent(ancestor).orElse(null)) {
            if (ancestor instanceof SyntaxError || ancestor instanceof AlternativeNode
                || ancestor instanceof CppClass) return false;
            if (ancestor instanceof Function owner) {
                return owner.bodyOptional().orElse(null) == child && !owner.isMethodConst()
                    && graph.parent(owner).orElse(null) instanceof TranslationUnit unit
                    && unit.declarationSequenceKnown() && unit.declarations().contains(owner);
            }
        }
        return false;
    }

    static boolean supported(final Graph graph, final Parameter parameter) {
        if (!ordinarySyntax(graph, parameter)) return false;
        final Node function = ParameterScopeRules.callableOwner(graph, parameter);
        final Node parent = graph.parent(function).orElse(null);
        if (parent instanceof Block block && !DefaultArgumentHistory.supportedBlock(graph, block)) return false;
        // Reject contradictory imported scope facts instead of exposing an outer name.
        final Scope local = uniqueScope(graph, function);
        final Scope outer = uniqueScope(graph, parent);
        return local != null && outer != null
            && graph.incoming(function, Relation.DECLARES).equals(Set.of(outer))
            && graph.edges(local).stream().filter(edge -> edge.relation() == Relation.PARENT_SCOPE)
                .map(edge -> edge.node()).toList().equals(List.of(outer));
    }

    /** Only committed syntax may introduce declaration-context lookup dependencies. */
    static boolean hasWrittenNamedCall(final Graph graph) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance)
            .anyMatch(call -> {
                final Parameter owner = writtenOwner(graph, call);
                return owner != null && ordinarySyntax(graph, owner) && committedPath(graph, call, owner);
            });
    }

    private static boolean committedPath(final Graph graph, final Node expression, final Parameter owner) {
        for (Node child = expression, current = graph.parent(child).orElse(null); current != null;
             child = current, current = graph.parent(current).orElse(null)) {
            if (child instanceof SyntaxError || current instanceof SyntaxError) return false;
            if (current instanceof AlternativeNode alternative) {
                for (final Node candidate : alternative.alternatives()) {
                    if (candidate == child) return false;
                }
            }
            if (current == owner) return true;
        }
        return false;
    }

    static boolean supportedCall(final Graph graph, final NamedCall call, final Parameter owner) {
        if (owner == null || !supported(graph, owner) || !committedPath(graph, call, owner)) return false;
        final Node callable = ParameterScopeRules.callableOwner(graph, owner);
        try {
            return graph.scope(call).orElse(null) == uniqueScope(graph, callable);
        } catch (final IllegalStateException malformedScope) {
            return false;
        }
    }

    /** A locally invalid or recovered expression must not gain semantic proof through an enclosing type. */
    static boolean cleanExpression(final Graph graph, final Node expression) {
        final var pending = new ArrayDeque<Node>();
        pending.push(expression);
        while (!pending.isEmpty()) {
            final Node current = pending.pop();
            if (current instanceof SyntaxError || current instanceof AlternativeNode
                || graph.property(current, Properties.INVALID_DEFAULT_NAME).orElse(false)) return false;
            for (final var role : current.type().children()) {
                for (final Node child : current.children(role.tag())) pending.push(child);
            }
        }
        return true;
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
