/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.BaseLexer;
import com.kniazkov.cpg.parser.SourceCursor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;

/** Presents logical C++ characters while keeping the cursor in physical source coordinates. */
final class SplicedSource implements BaseLexer.Input {

    private final SourceCursor<Void> cursor;

    SplicedSource(final StringSource source) {
        cursor = new SourceCursor<>(source);
    }

    @Override
    public int peek(final int distance) {
        int offset = 0;
        for (int index = 0; index <= distance; index++) {
            int length;
            while ((length = spliceLength(offset)) != 0) {
                offset += length;
            }
            final int unit = cursor.peek(offset);
            if (index == distance || unit == SourceCursor.EOF) {
                return unit;
            }
            offset++;
        }
        throw new AssertionError("Negative logical lookahead");
    }

    @Override
    public int advance() {
        skipSplices();
        return cursor.advance();
    }

    @Override
    public SourceCursor.Mark mark() {
        // A splice between tokens belongs to neither token.
        skipSplices();
        return cursor.mark();
    }

    @Override
    public Fragment fragmentFrom(final SourceCursor.Mark start) {
        return cursor.fragmentFrom(start);
    }

    void skipSplices() {
        int length;
        while ((length = spliceLength(0)) != 0) {
            for (int index = 0; index < length; index++) {
                cursor.advance();
            }
        }
    }

    private int spliceLength(final int offset) {
        if (cursor.peek(offset) != '\\') {
            return 0;
        }
        // CRLF is one physical line ending; both code units must disappear logically.
        return switch (cursor.peek(offset + 1)) {
            case '\n' -> 2;
            case '\r' -> cursor.peek(offset + 2) == '\n' ? 3 : 2;
            default -> 0;
        };
    }
}
