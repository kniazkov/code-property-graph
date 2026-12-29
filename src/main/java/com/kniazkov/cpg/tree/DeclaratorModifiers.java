/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator;
import java.util.ArrayList;
import java.util.List;

/** Shared semantic projection of direct and grouped declarators. */
final class DeclaratorModifiers {
    private DeclaratorModifiers() { }

    static List<DeclaratorModifier> flatten(final List<? extends DeclaratorOperator> operators,
                                            final ParenthesizedDeclarator group,
                                            final List<? extends DeclaratorSuffix> suffixes) {
        final var semantic = new ArrayList<DeclaratorModifier>(operators);
        // In each level the rightmost suffix applies to the base first; grouping
        // then moves interpretation to the next inner level.
        semantic.addAll(suffixes.reversed());
        for (ParenthesizedDeclarator current = group; current != null; current = current.group().orElse(null)) {
            semantic.addAll(current.operators());
            semantic.addAll(current.suffixes().reversed());
        }
        return List.copyOf(semantic);
    }
}
