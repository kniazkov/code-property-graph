/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.While;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppAnonymousUnion;
import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Builds lexical scope boundaries for the supported C++03 syntax on a prepared tree. */
public final class ScopePass implements Pass {

    @Override
    public void run(final Graph input, final Writer writer) {
        final var pending = new ArrayDeque<Visit>();
        pending.push(new Visit(input.root(), null));
        while (!pending.isEmpty()) {
            final Visit visit = pending.pop();
            final Node node = visit.node();
            Scope enclosing = visit.enclosing();
            if (ControlledScopeRules.controlledPrototype(input, node)) {
                // One synthetic substatement scope holds the function name.
                // The function's own HAS_SCOPE still denotes its parameter
                // scope; the parent of that scope is the implicit block.
                final var implicit = new Scope(node.fragment().orElse(null));
                if (enclosing != null) writer.addEdge(implicit, enclosing, Relation.PARENT_SCOPE);
                enclosing = implicit;
            }
            if (opensScope(input, node)) {
                final var own = new Scope(node.fragment().orElse(null));
                writer.addEdge(node, own, Relation.HAS_SCOPE);
                // The scope flows only into this subtree; it cannot leak to a sibling statement.
                if (enclosing != null) {
                    writer.addEdge(own, enclosing, Relation.PARENT_SCOPE);
                }
                enclosing = own;
            }
            final List<? extends Node> candidates = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            final var roles = new ArrayList<>(node.type().children());
            for (final var role : roles.reversed()) {
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (candidates.stream().noneMatch(candidate -> candidate == child)) {
                        pending.push(new Visit(child, enclosing));
                    }
                }
            }
        }
    }

    static boolean opensScope(final Graph graph, final Node node) {
        return node instanceof TranslationUnit || node instanceof CppAnonymousUnion || node instanceof CppAnonymousClassSpecifier || node instanceof CppClass clazz && clazz.isDefinition() || node instanceof Function
            || node instanceof Constructor || node instanceof FunctionSuffix suffix && ParameterScopeRules.recursive(graph, suffix)
            || node instanceof Block || node instanceof For
            || node instanceof If branch && branch.conditionDeclaration().isPresent()
            || node instanceof While loop && loop.conditionDeclaration().isPresent()
            || node instanceof Switch selection && selection.conditionDeclaration().isPresent()
            || ControlledScopeRules.controlledDeclaration(graph, node);
    }

    private record Visit(Node node, Scope enclosing) {
    }
}
