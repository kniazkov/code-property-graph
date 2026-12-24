/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Common storage for a control statement's fragment and fixed child roles. */
abstract class ControlStatement implements Statement {

    private final Fragment fragment;
    private final Map<String, List<Node>> children;

    ControlStatement(final Fragment fragment, final Map<String, List<Node>> children) {
        this.fragment = fragment;
        this.children = children;
    }

    static boolean validConditionDeclaration(final Declaration declaration) {
        // A declaration-condition contains one initialized written entity, not
        // a declaration list, typedef, or an invented expression.
        return declaration == null || !declaration.isTypedef() && declaration.storageClass().isEmpty()
            && declaration.initDeclarators().size() == 1 && declaration.declarators().size() == 1
            && declaration.declarators().getFirst().initializer().isPresent()
            && declaration.declarators().getFirst().modifiers().stream().noneMatch(ArraySpecifier.class::isInstance);
    }

    static boolean validCondition(final Expression expression, final Declaration declaration,
                                  final AmbiguousCondition ambiguity, final boolean optional) {
        final int count = (expression == null ? 0 : 1) + (declaration == null ? 0 : 1) + (ambiguity == null ? 0 : 1);
        return (count == 1 || optional && count == 0) && validConditionDeclaration(declaration);
    }

    static List<Node> optional(final Node child) {
        return child == null ? List.of() : List.of(child);
    }

    final <N extends Node> Optional<N> child(final String tag, final Class<N> type) {
        final List<Node> nodes = children(tag);
        return nodes.isEmpty() ? Optional.empty() : Optional.of(type.cast(nodes.getFirst()));
    }

    @Override
    public final Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    @Override
    public final Map<Property<?>, Object> properties() {
        return Map.of();
    }

    @Override
    public final List<Node> children(final String tag) {
        return tag == null ? List.of() : children.getOrDefault(tag, List.of());
    }
}
