/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.tree.Node;
import java.util.Objects;

/**
 * A result that is ready only when its producer succeeds for this exact syntax node.
 * The scope is a node identity, not a source range or a structurally equal node.
 */
record ScopedResult(AnalysisProduct product, Node scope) {

    ScopedResult {
        Objects.requireNonNull(product, "product");
        Objects.requireNonNull(scope, "scope");
    }

    @Override
    public boolean equals(final Object other) {
        // Equal-looking syntax nodes can represent distinct analysis scopes.
        return other instanceof ScopedResult result
            && product.equals(result.product) && scope == result.scope;
    }

    @Override
    public int hashCode() {
        return 31 * product.hashCode() + System.identityHashCode(scope);
    }

    @Override
    public String toString() {
        return product.name() + "@" + Integer.toHexString(System.identityHashCode(scope));
    }
}
