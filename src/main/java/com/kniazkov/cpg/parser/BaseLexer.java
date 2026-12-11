/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntPredicate;

/** Shared scanning routines. Subclasses supply token kinds, trivia, and error policy. */
public abstract class BaseLexer<T> {

    protected static final int EOF = SourceCursor.EOF;

    private final Input input;

    /** Uses original UTF-16 code units without language-specific transformations. */
    protected BaseLexer(final StringSource source) {
        this(new PhysicalInput(new SourceCursor<>(source)));
    }

    /** Uses a language-specific view whose marks still refer to the physical source. */
    protected BaseLexer(final Input input) {
        this.input = Objects.requireNonNull(input, "input");
    }

    /** Consumes whitespace and comments as defined by the language. */
    protected abstract void skipTrivia();

    /** Consumes at least one code unit and returns a token; called only before EOF. */
    protected abstract T readToken();

    /** Returns the language's EOF token at the physical end of input. */
    protected abstract T endToken();

    /** Reads the remaining tokens, including EOF, into an immutable list. */
    protected final List<T> scanTokens() {
        final List<T> tokens = new ArrayList<>();
        skipTrivia();
        while (peek() != EOF) {
            tokens.add(readToken());
            skipTrivia();
        }
        tokens.add(endToken());
        return List.copyOf(tokens);
    }

    protected final int peek() {
        return input.peek(0);
    }

    protected final int peek(final int distance) {
        return input.peek(distance);
    }

    protected final int advance() {
        return input.advance();
    }

    protected final SourceCursor.Mark mark() {
        return input.mark();
    }

    protected final Fragment fragmentFrom(final SourceCursor.Mark start) {
        return input.fragmentFrom(start);
    }

    /** Consumes and returns the maximal run of units accepted by the supplied predicate. */
    protected final String readWhile(final IntPredicate predicate) {
        final StringBuilder spelling = new StringBuilder();
        int unit;
        while ((unit = peek()) != EOF && predicate.test(unit)) {
            spelling.append((char) advance());
        }
        return spelling.toString();
    }

    /** Consumes a run without allocating its spelling. */
    protected final void skipWhile(final IntPredicate predicate) {
        int unit;
        while ((unit = peek()) != EOF && predicate.test(unit)) {
            advance();
        }
    }

    /** Skips through the first occurrence of a nonempty delimiter, or stops at EOF. */
    protected final boolean skipThrough(final String delimiter) {
        if (delimiter.isEmpty()) {
            throw new IllegalArgumentException("Empty delimiter");
        }
        while (peek() != EOF) {
            int matched = 0;
            while (matched < delimiter.length() && peek(matched) == delimiter.charAt(matched)) {
                matched++;
            }
            if (matched == delimiter.length()) {
                skip(matched);
                return true;
            }
            advance();
        }
        return false;
    }

    /** Takes the longest candidate at the current position, or leaves input untouched. */
    protected final String readLongest(final Set<String> candidates, final int maxLength) {
        final StringBuilder prefix = new StringBuilder();
        for (int index = 0; index < maxLength; index++) {
            final int unit = peek(index);
            if (unit == EOF) {
                break;
            }
            prefix.append((char) unit);
        }
        // Look ahead before consuming so shorter alternatives cannot shadow longer ones.
        for (int length = prefix.length(); length > 0; length--) {
            final String spelling = prefix.substring(0, length);
            if (candidates.contains(spelling)) {
                skip(length);
                return spelling;
            }
        }
        return "";
    }

    /** Consumes one Unicode character, preserving an unpaired surrogate if present. */
    protected final String readCharacter() {
        final int unit = advance();
        if (unit == EOF) {
            return "";
        }
        final char first = (char) unit;
        // Treat a surrogate pair atomically so error recovery can cover the whole character.
        if (Character.isHighSurrogate(first) && Character.isLowSurrogate((char) peek())) {
            return new String(new char[]{first, (char) advance()});
        }
        return String.valueOf(first);
    }

    private void skip(final int length) {
        for (int index = 0; index < length; index++) {
            advance();
        }
    }

    /** Logical lookahead backed by a cursor in the original source. */
    public interface Input {
        int peek(int distance);

        int advance();

        SourceCursor.Mark mark();

        Fragment fragmentFrom(SourceCursor.Mark start);
    }

    private record PhysicalInput(SourceCursor<Void> cursor) implements Input {
        @Override
        public int peek(final int distance) {
            return cursor.peek(distance);
        }

        @Override
        public int advance() {
            return cursor.advance();
        }

        @Override
        public SourceCursor.Mark mark() {
            return cursor.mark();
        }

        @Override
        public Fragment fragmentFrom(final SourceCursor.Mark start) {
            return cursor.fragmentFrom(start);
        }
    }
}
