/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.ComputedType;
import java.util.List;
import java.util.Objects;

/** A complete fixed functional type projected from graph relations, in parameter order. */
public record FunctionSignature(ComputedType result, List<ComputedType> parameters) {
    public FunctionSignature {
        Objects.requireNonNull(result);
        parameters = List.copyOf(parameters);
    }
}
