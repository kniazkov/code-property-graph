/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import java.util.List;

/** An independent position in an immutable token sequence ending in an EOF token. */
final class TokenCursor<T> {

    private final List<T> tokens;
    private int index;

    TokenCursor(final List<T> tokens) {
        this.tokens = List.copyOf(tokens);
        if (this.tokens.isEmpty()) {
            throw new IllegalArgumentException("Token sequence must end in EOF");
        }
    }

    T peek() {
        return tokens.get(index);
    }

    T advance() {
        final T current = peek();
        // Stay on the end token so callers can safely inspect EOF after consuming it.
        if (index < tokens.size() - 1) {
            index++;
        }
        return current;
    }
}
