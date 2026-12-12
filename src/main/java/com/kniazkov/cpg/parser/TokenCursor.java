/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import java.util.List;
import java.util.Objects;

/** An independent position in an immutable token sequence ending in an EOF token. */
public final class TokenCursor<T> {

    private final List<T> tokens;
    private int index;

    /** Starts at the first token; the last entry must represent EOF. */
    public TokenCursor(final List<T> tokens) {
        this.tokens = List.copyOf(tokens);
        if (this.tokens.isEmpty()) {
            throw new IllegalArgumentException("Token sequence must end in EOF");
        }
    }

    private TokenCursor(final List<T> tokens, final int index) {
        this.tokens = tokens;
        this.index = index;
    }

    /** Starts an independent cursor at the same position over the same immutable snapshot. */
    public TokenCursor<T> fork() {
        return new TokenCursor<>(tokens, index);
    }

    /** Moves to a saved position in this token snapshot. */
    public void restore(final int position) {
        index = Objects.checkIndex(position, tokens.size());
    }

    /** Returns the current token without moving the cursor. */
    public T peek() {
        return peek(0);
    }

    /** Looks ahead without consuming tokens, clamping to the sticky EOF token. */
    public T peek(final int distance) {
        if (distance < 0) {
            throw new IllegalArgumentException("Lookahead distance must be nonnegative");
        }
        return tokens.get(index + Math.min(distance, tokens.size() - 1 - index));
    }

    /** Returns the index of the current token, including the terminal EOF token. */
    public int position() {
        return index;
    }

    /** Reads an immutable snapshot token by index without moving the cursor. */
    public T tokenAt(final int position) {
        return tokens.get(position);
    }

    /** Consumes the current token, staying on EOF when reached. */
    public T advance() {
        final T current = peek();
        // Stay on the end token so callers can safely inspect EOF after consuming it.
        if (index < tokens.size() - 1) {
            index++;
        }
        return current;
    }
}
