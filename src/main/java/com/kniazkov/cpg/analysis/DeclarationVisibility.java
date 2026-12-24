/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;

/** Compares a use with an exclusive declaration boundary, without guessing across physical source occurrences. */
enum DeclarationVisibility {
    VISIBLE,
    LATER,
    UNKNOWN;

    static DeclarationVisibility at(final Graph graph, final Node declaration, final Node use, final boolean recoverRawName) {
        final var owner = unit(graph, declaration);
        if (owner != unit(graph, use)) {
            return UNKNOWN;
        }
        final var boundary = graph.property(declaration, Properties.DECLARATION_ORDER);
        final var ownPosition = graph.property(use, Properties.TOKEN_ORDINAL);
        final Integer position = ownPosition.orElseGet(() ->
            recoverRawName && use instanceof Variable ? recoveryPosition(graph, use) : null);
        if (boundary.isPresent() && position != null && owner != null) {
            // The boundary is exclusive: it is the first token after the complete declarator.
            return boundary.orElseThrow() <= position ? VISIBLE : LATER;
        }
        if (boundary.isPresent() || position != null || ownPosition.isPresent()
            || graph.property(declaration, Properties.TOKEN_ORDINAL).isPresent()) {
            return UNKNOWN; // Mixed modern/legacy evidence cannot be compared physically.
        }
        return legacy(graph, declaration, use);
    }

    private static Integer recoveryPosition(final Graph graph, final Node use) {
        for (Node current = graph.parent(use).orElse(null); current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof ErrorExpression error) {
                // Recovered arguments are not tokens of the successful translation stream.
                // The emitted error placeholder anchors name lookup only, not call/evaluation order.
                return error.property(Properties.RECOVERY_ORDINAL).orElse(null);
            }
            if (current instanceof TranslationUnit) break;
        }
        return null;
    }

    private static TranslationUnit unit(final Graph graph, final Node node) {
        for (Node current = node; current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof TranslationUnit unit) return unit;
        }
        return null;
    }

    private static DeclarationVisibility legacy(final Graph graph, final Node declaration, final Node use) {
        final var point = graph.property(declaration, Properties.DECLARATION_OFFSET);
        final var written = declaration.fragment().orElse(null);
        final var occurrence = use.fragment().orElse(null);
        if (point.isEmpty() || written == null || occurrence == null || written.source() != occurrence.source()
            || graph.edges(declaration).stream().anyMatch(edge -> edge.relation() == Relation.HAS_MACRO_EXPANSION)
            || graph.edges(use).stream().anyMatch(edge -> edge.relation() == Relation.HAS_MACRO_EXPANSION)) {
            return UNKNOWN;
        }
        final var declarationIncludes = graph.edges(declaration).stream().filter(edge -> edge.relation() == Relation.FROM_INCLUDE)
            .collect(java.util.stream.Collectors.toSet());
        final var useIncludes = graph.edges(use).stream().filter(edge -> edge.relation() == Relation.FROM_INCLUDE)
            .collect(java.util.stream.Collectors.toSet());
        if (!declarationIncludes.equals(useIncludes)) return UNKNOWN;
        return point.orElseThrow() <= occurrence.begin().offset() ? VISIBLE : LATER;
    }
}
