/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SourceTest {

    @Test
    void slicesTheOriginalStringAtEveryUtf16Boundary() {
        final String contents = "a\t😀\r\nb\rc\n";
        final var source = new StringSource("test/Example.cpp", contents);
        assertEquals("test/Example.cpp", source.name());
        for (int begin = 0; begin <= contents.length(); begin++) {
            for (int end = begin; end <= contents.length(); end++) {
                final Fragment fragment = source.fragment(begin, end);
                assertSame(source, fragment.source());
                assertEquals(begin, fragment.begin().offset());
                assertEquals(end, fragment.end().offset());
                assertEquals(contents.substring(begin, end), source.text(fragment));
            }
        }
    }

    @Test
    void countsLinesForLfCrLfAndLoneCr() {
        assertEquals(new Position(2, 1, 2), new StringSource("a\nb").positionAt(2));
        final var crlf = new StringSource("a\r\nb");
        assertEquals(new Position(2, 1, 3), crlf.positionAt(3));
        assertEquals(new Position(1, 3, 2), crlf.positionAt(2));
        assertEquals(new Position(2, 1, 2), new StringSource("a\rb").positionAt(2));

        final var mixed = new StringSource("a\r\n\rb\nc\r");
        assertEquals(new Position(1, 1, 0), mixed.positionAt(0));
        assertEquals(new Position(2, 1, 3), mixed.positionAt(3));
        assertEquals(new Position(3, 1, 4), mixed.positionAt(4));
        assertEquals(new Position(4, 1, 6), mixed.positionAt(6));
        assertEquals(new Position(5, 1, 8), mixed.positionAt(8));
    }

    @Test
    void countsTabsAndSupplementaryCharactersInUtf16Columns() {
        final var source = new StringSource("\t😀x");
        assertEquals(new Position(1, 2, 1), source.positionAt(1));
        assertEquals(new Position(1, 3, 2), source.positionAt(2));
        assertEquals(new Position(1, 4, 3), source.positionAt(3));
        assertEquals("😀", source.text(source.fragment(1, 3)));
        assertEquals(new Position(1, 5, 4), source.positionAt(4));
    }

    @Test
    void supportsEmptyUnnamedAndMetadataOnlySources() {
        final var empty = new StringSource("");
        assertEquals("", empty.name());
        assertEquals(new Position(1, 1, 0), empty.positionAt(0));
        assertEquals("", empty.text(empty.fragment(0, 0)));

        final var metadata = new MetadataSource("missing.cpp");
        final var start = new Position(14, 3, 300);
        final var end = new Position(14, 9, 306);
        final var saved = new Fragment(metadata, start, end);
        assertEquals("missing.cpp", saved.source().name());
        assertEquals("", metadata.text(saved));
        assertEquals(start, saved.begin());
        assertEquals(end, saved.end());
        assertEquals("", new MetadataSource("").name());
        assertEquals("", Fragment.EMPTY.source().text(Fragment.EMPTY));
    }

    @Test
    void rejectsInvalidOffsetsReversedRangesAndForeignFragments() {
        final var source = new StringSource("abc");
        assertThrows(IndexOutOfBoundsException.class, () -> source.positionAt(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> source.positionAt(4));
        assertThrows(IllegalArgumentException.class, () -> source.fragment(2, 1));

        final var other = new StringSource("abc");
        final var fragment = other.fragment(0, 1);
        assertThrows(IllegalArgumentException.class, () -> source.text(fragment));
        assertThrows(IllegalArgumentException.class, () -> new MetadataSource("").text(fragment));
    }
}
