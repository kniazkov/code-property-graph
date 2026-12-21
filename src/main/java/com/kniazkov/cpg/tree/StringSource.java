/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * An immutable source backed by an original, unmodified Java string.
 */
public final class StringSource implements Source {

    private final String name;
    private final String contents;
    private final String identity;
    private final int[] lineStarts;

    /**
     * Creates an unnamed source.
     *
     * @param contents the original source text
     */
    public StringSource(final String contents) {
        this("", contents);
    }

    /**
     * Creates a source with the given name and text.
     *
     * @param name     the source name, or an empty string for an unnamed source
     * @param contents the original source text
     */
    public StringSource(final String name, final String contents) {
        this(name, contents, name);
    }

    /** Creates a snapshot with an opaque provider-defined resource identity. */
    public StringSource(final String name, final String contents, final String identity) {
        this.identity = Objects.requireNonNull(identity, "identity");
        this.name = Objects.requireNonNull(name, "name");
        this.contents = Objects.requireNonNull(contents, "contents");
        this.lineStarts = indexLines(contents);
    }

    /** Returns the resource identity, which can be shared by differently named snapshots. */
    public String identity() {
        return identity;
    }

    @Override
    public String name() {
        return name;
    }

    /**
     * Returns the complete original text, for consumers that have not yet created fragments.
     *
     * @return the original source text
     */
    public String text() {
        return contents;
    }

    @Override
    public String text(final Fragment fragment) {
        if (fragment.source() != this) {
            throw new IllegalArgumentException("fragment belongs to another source");
        }
        return contents.substring(fragment.begin().offset(), fragment.end().offset());
    }

    /**
     * Converts a UTF-16 offset, including the end of the source, to a position.
     *
     * <p>LF, CRLF and lone CR each end one line. The offset between CR and LF
     * is still on the previous line. Tabs occupy one column, and a
     * supplementary character occupies two.</p>
     *
     * @param offset the zero-based UTF-16 offset
     * @return the position with one-based line and column
     * @throws IndexOutOfBoundsException if the offset is outside the source
     */
    public Position positionAt(final int offset) {
        if (offset < 0 || offset > contents.length()) {
            throw new IndexOutOfBoundsException("source offset: " + offset);
        }
        final int index = Arrays.binarySearch(lineStarts, offset);
        final int line = index >= 0 ? index : -index - 2;
        return new Position(line + 1, offset - lineStarts[line] + 1, offset);
    }

    /**
     * Creates a fragment using this source's coordinates.
     *
     * @param begin the inclusive UTF-16 offset
     * @param end   the exclusive UTF-16 offset
     * @return the fragment
     */
    public Fragment fragment(final int begin, final int end) {
        return new Fragment(this, positionAt(begin), positionAt(end));
    }

    private static int[] indexLines(final String text) {
        final IntStream.Builder starts = IntStream.builder().add(0);
        for (int offset = 0; offset < text.length(); offset++) {
            final char character = text.charAt(offset);
            if (character == '\r') {
                if (offset + 1 < text.length() && text.charAt(offset + 1) == '\n') {
                    offset++;
                }
                starts.add(offset + 1);
            } else if (character == '\n') {
                starts.add(offset + 1);
            }
        }
        return starts.build().toArray();
    }
}
