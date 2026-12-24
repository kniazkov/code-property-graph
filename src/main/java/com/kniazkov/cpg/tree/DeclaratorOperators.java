/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import java.util.ArrayList;
import java.util.List;

/** Ordered local prefix operators with the historical pointer-only child role. */
public final class DeclaratorOperators {
    private final List<DeclaratorOperator> operators;
    private final List<PointerSpecifier> pointers;
    private final List<Node> pointerNodes;
    private final List<Node> operatorNodes;

    public DeclaratorOperators(final List<? extends DeclaratorOperator> operators) {
        this.operators = List.copyOf(operators);
        pointers = this.operators.stream().filter(PointerSpecifier.class::isInstance).map(PointerSpecifier.class::cast).toList();
        // A level has exactly one structural representation; old all-star JSON remains identical.
        final boolean legacy = pointers.size() == this.operators.size();
        pointerNodes = legacy ? List.copyOf(pointers) : List.of();
        operatorNodes = legacy ? List.of() : List.copyOf(this.operators);
    }

    public List<DeclaratorOperator> operators() { return operators; }
    public List<PointerSpecifier> pointers() { return pointers; }
    public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.POINTER -> pointerNodes;
            case Identifiers.DECLARATOR_OPERATOR -> operatorNodes;
            default -> List.of();
        };
    }

    /** Reject conflicting nonempty roles during deserialization and immutable replacement. */
    public static final class Builder {
        private List<DeclaratorOperator> pointers = List.of();
        private List<DeclaratorOperator> operators = List.of();

        public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!Identifiers.POINTER.equals(tag) && !Identifiers.DECLARATOR_OPERATOR.equals(tag)) {
                return false;
            }
            final boolean legacy = Identifiers.POINTER.equals(tag);
            if (!nodes.isEmpty() && !(legacy ? operators : pointers).isEmpty()) {
                return false;
            }
            final var parsed = new ArrayList<DeclaratorOperator>(nodes.size());
            for (final Node node : nodes) {
                if (!(node instanceof DeclaratorOperator operator) || legacy && !(operator instanceof PointerSpecifier)) {
                    return false;
                }
                parsed.add(operator);
            }
            if (legacy) {
                pointers = List.copyOf(parsed);
            } else {
                operators = List.copyOf(parsed);
            }
            return true;
        }

        public List<DeclaratorOperator> create() { return operators.isEmpty() ? pointers : operators; }
    }
}
