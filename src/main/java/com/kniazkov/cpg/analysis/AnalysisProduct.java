/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Property;
import java.util.Objects;
import java.util.Set;

/**
 * A named stage of analysis and the graph relations and properties it produces.
 * Argument typing and call-result typing both write HAS_TYPE, but become ready
 * at different points in the plan and must remain separate products.
 */
record AnalysisProduct(String name, Set<Relation> relations, Set<Property<?>> properties) {

    AnalysisProduct {
        if (Objects.requireNonNull(name, "name").isBlank()) {
            throw new IllegalArgumentException("Analysis product name is blank");
        }
        relations = Set.copyOf(relations);
        properties = Set.copyOf(properties);
    }
}
