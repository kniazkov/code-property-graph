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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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
            final int unit = translated(offset);
            if (index == distance || unit == SourceCursor.EOF) {
                return unit;
            }
            offset += physicalWidth(offset);
        }
        throw new AssertionError("Negative logical lookahead");
    }

    @Override
    public int advance() {
        skipSplices();
        final int unit = translated(0);
        consume(physicalWidth(0));
        return unit;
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

    /** Reads one logical line; its physical fragment includes the ending, if present. */
    Optional<LogicalLine> nextLine() {
        final var start = cursor.mark();
        final var text = new StringBuilder();
        final var units = new ArrayList<Fragment>();
        while (true) {
            final var unitStart = mark();
            final int unit = advance();
            if (unit == SourceCursor.EOF) {
                final Fragment physical = fragmentFrom(start);
                return physical.begin().equals(physical.end()) ? Optional.empty()
                    : Optional.of(new LogicalLine(text.toString(), physical, List.copyOf(units)));
            }
            if (unit == '\r' || unit == '\n') {
                // Only a physically adjacent LF is part of this CRLF terminator.
                if (unit == '\r' && cursor.peek() == '\n') {
                    cursor.advance();
                }
                return Optional.of(new LogicalLine(text.toString(), fragmentFrom(start), List.copyOf(units)));
            }
            text.append((char) unit);
            units.add(fragmentFrom(unitStart));
        }
    }

    /** Per-code-unit fragments omit removed splices; the enclosing range retains original spelling. */
    record LogicalLine(String text, Fragment physical, List<Fragment> units) {
    }

    int physicalUnit() {
        return cursor.peek();
    }

    int physicalOffset() {
        return cursor.position().offset();
    }

    void skipPhysicalTo(final int end) {
        // Directive ranges end before the retained newline; never translate text inside one again.
        consume(end - physicalOffset());
    }

    SourceCursor<Void>.Trial trial() {
        return cursor.trial();
    }

    void skipSplices() {
        int length;
        while ((length = spliceLength(0)) != 0) {
            consume(length);
        }
    }

    private void consume(final int length) {
        for (int index = 0; index < length; index++) {
            cursor.advance();
        }
    }

    private int spliceLength(final int offset) {
        if (translated(offset) != '\\') {
            return 0;
        }
        // Check the physical newline after either spelling of the backslash.
        final int width = physicalWidth(offset);
        return switch (cursor.peek(offset + width)) {
            case '\n' -> width + 1;
            case '\r' -> cursor.peek(offset + width + 1) == '\n' ? width + 2 : width + 1;
            default -> 0;
        };
    }

    private int physicalWidth(final int offset) {
        return trigraph(offset) == SourceCursor.EOF ? 1 : 3;
    }

    private int translated(final int offset) {
        final int replacement = trigraph(offset);
        return replacement == SourceCursor.EOF ? cursor.peek(offset) : replacement;
    }

    private int trigraph(final int offset) {
        // Recognize only adjacent physical units; removing a splice cannot create a trigraph.
        if (cursor.peek(offset) != '?' || cursor.peek(offset + 1) != '?') {
            return SourceCursor.EOF;
        }
        return switch (cursor.peek(offset + 2)) {
            case '=' -> '#';
            case '/' -> '\\';
            case '\'' -> '^';
            case '(' -> '[';
            case ')' -> ']';
            case '!' -> '|';
            case '<' -> '{';
            case '>' -> '}';
            case '-' -> '~';
            default -> SourceCursor.EOF;
        };
    }
}
