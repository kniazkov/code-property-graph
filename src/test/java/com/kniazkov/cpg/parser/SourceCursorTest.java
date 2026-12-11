/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;

class SourceCursorTest {

    @Test
    void readsPhysicalCoordinatesForEachNewlineConvention() {
        for (final String newline : List.of("\n", "\r\n", "\r")) {
            final var cursor = new SourceCursor<String>(new StringSource("a" + newline + "b"));
            assertEquals('a', cursor.advance());
            for (int index = 0; index < newline.length(); index++) {
                assertEquals(newline.charAt(index), cursor.advance());
            }
            assertEquals('b', cursor.peek());
            assertEquals(new Position(2, 1, 1 + newline.length()), cursor.position());
        }
    }

    @Test
    void restoresPhysicalPositionsAcrossCrLfAndSurrogatePair() {
        final var source = new StringSource("named.cpp", "a\r\n\uD83D\uDE00b");
        final var cursor = new SourceCursor<String>(source);
        cursor.advance();
        final var beforeCr = cursor.mark();
        assertEquals('\r', cursor.advance());
        assertEquals(new Position(1, 3, 2), cursor.position());
        assertEquals('\n', cursor.advance());
        final var beforePair = cursor.mark();
        assertEquals('\uD83D', cursor.advance());
        assertEquals('\uDE00', cursor.advance());
        assertEquals(new Position(2, 3, 5), cursor.position());
        final var pair = cursor.fragmentFrom(beforePair);
        assertSame(source, pair.source());
        assertEquals("\uD83D\uDE00", source.text(pair));
        assertEquals("\r\n\uD83D\uDE00", source.text(cursor.fragmentFrom(beforeCr)));

        cursor.restore(beforePair);
        assertEquals(new Position(2, 1, 3), cursor.position());
        assertEquals('\uD83D', cursor.peek());
        cursor.restore(beforeCr);
        assertEquals(new Position(1, 2, 1), cursor.position());
        assertEquals('\r', cursor.peek());
    }

    @Test
    void lookaheadAndEofKeepIndependentReadersInBounds() {
        final var source = new StringSource("a\0b");
        final var left = new SourceCursor<String>(source);
        final var right = new SourceCursor<String>(source);
        assertEquals(0, left.peek(1));
        assertEquals('b', left.peek(2));
        assertEquals(SourceCursor.EOF, left.peek(Integer.MAX_VALUE));
        assertEquals('a', left.advance());
        assertEquals('a', right.peek());
        assertThrows(IllegalArgumentException.class, () -> right.restore(left.mark()));
        assertThrows(IllegalArgumentException.class, () -> left.peek(-1));
        assertEquals(0, left.advance());
        assertEquals('b', left.advance());
        assertEquals(SourceCursor.EOF, left.advance());
        assertEquals(new Position(1, 4, 3), left.position());
        assertEquals(new Position(1, 1, 0), right.position());

        final var empty = new SourceCursor<String>(new StringSource(""));
        assertEquals(SourceCursor.EOF, empty.peek());
        assertEquals(SourceCursor.EOF, empty.advance());
        assertEquals(empty.position(), empty.fragmentFrom(empty.mark()).end());
    }

    @Test
    void failedAlternativeRollsBackEvenIfAnInnerTrialCommitted() {
        final var cursor = new SourceCursor<String>(new StringSource("abc"));
        cursor.report("before");
        try (var outer = cursor.trial()) {
            assertEquals('a', cursor.advance());
            cursor.report("rejected outer");
            try (var inner = cursor.trial()) {
                assertEquals('b', cursor.advance());
                cursor.report("rejected inner");
                inner.commit();
            }
            assertEquals(List.of("before"), cursor.diagnostics());
            assertEquals(new Position(1, 3, 2), cursor.position());
        }
        assertEquals(new Position(1, 1, 0), cursor.position());
        assertEquals(List.of("before"), cursor.diagnostics());

        try (var accepted = cursor.trial()) {
            assertEquals('a', cursor.advance());
            try (var discarded = cursor.trial()) {
                assertEquals('b', cursor.advance());
                cursor.report("rejected nested alternative");
            }
            assertEquals('b', cursor.peek());
            cursor.report("accepted");
            accepted.commit();
        }
        assertEquals(new Position(1, 2, 1), cursor.position());
        assertEquals(List.of("before", "accepted"), cursor.diagnostics());
        assertThrows(UnsupportedOperationException.class, () -> cursor.diagnostics().clear());
    }

    @Test
    void rejectsFinishingATrialOutOfOrder() {
        final var cursor = new SourceCursor<String>(new StringSource("a"));
        try (var outer = cursor.trial(); var inner = cursor.trial()) {
            assertThrows(IllegalStateException.class, outer::commit);
            assertThrows(IllegalStateException.class, outer::close);
            inner.commit();
            outer.commit();
        }
    }
}
