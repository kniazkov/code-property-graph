/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One reader of immutable original source text. The cursor is mutable and confined to
 * one reader; multiple readers can share the same source without sharing state.
 *
 * @param <D> the caller's diagnostic type
 */
public final class SourceCursor<D> {

    /** Returned by reads at or beyond the end of the source. */
    public static final int EOF = -1;

    private final StringSource source;
    private final String text;
    private final List<D> diagnostics = new ArrayList<>();

    private int offset;
    private Trial active;

    /** Starts a reader at UTF-16 offset zero. */
    public SourceCursor(final StringSource source) {
        this.source = Objects.requireNonNull(source, "source");
        this.text = source.text();
    }

    /** Returns the current UTF-16 code unit, or {@link #EOF}. */
    public int peek() {
        return peek(0);
    }

    /**
     * Looks ahead without advancing. Distances count UTF-16 code units.
     *
     * @param distance the nonnegative distance from the current offset
     * @return the code unit at that distance, or {@link #EOF}
     */
    public int peek(final int distance) {
        if (distance < 0) {
            throw new IllegalArgumentException("Lookahead distance is negative");
        }
        // Subtract first so even a large lookahead cannot overflow an offset.
        return distance < text.length() - offset ? text.charAt(offset + distance) : EOF;
    }

    /** Returns and consumes the current code unit. At EOF, leaves the cursor in place. */
    public int advance() {
        final int unit = peek();
        if (unit != EOF) {
            offset++;
        }
        return unit;
    }

    /** Returns the physical position in the original text. */
    public Position position() {
        // Only the physical offset is mutable; the source derives line and column after rollback.
        return source.positionAt(offset);
    }

    /** Saves a position owned by this cursor. */
    public Mark mark() {
        return new Mark(this, offset);
    }

    /** Restores a position, without changing diagnostics. Use a trial to roll back both. */
    public void restore(final Mark mark) {
        offset = checkedOffset(mark);
    }

    /** Returns the original half-open range between a saved mark and this position. */
    public Fragment fragmentFrom(final Mark begin) {
        return source.fragment(checkedOffset(begin), offset);
    }

    /** Records a diagnostic, tentatively if a trial is active. */
    public void report(final D diagnostic) {
        diagnostics.add(Objects.requireNonNull(diagnostic, "diagnostic"));
    }

    /** Returns an immutable snapshot of committed diagnostics. */
    public List<D> diagnostics() {
        final int published = active == null ? diagnostics.size() : active.published;
        return List.copyOf(diagnostics.subList(0, published));
    }

    /** Opens a trial; closing without committing rolls back position and diagnostics. */
    public Trial trial() {
        active = new Trial(active);
        return active;
    }

    private int checkedOffset(final Mark mark) {
        if (Objects.requireNonNull(mark, "mark").owner != this) {
            throw new IllegalArgumentException("Mark belongs to a different cursor");
        }
        return mark.offset;
    }

    /** An opaque, reusable position belonging to the cursor that created it. */
    public static final class Mark {

        private final SourceCursor<?> owner;
        private final int offset;

        private Mark(final SourceCursor<?> owner, final int offset) {
            this.owner = owner;
            this.offset = offset;
        }
    }

    /** A speculative read. Nested trials must finish in reverse opening order. */
    public final class Trial implements AutoCloseable {

        private final Trial parent;
        private final int start = offset;
        private final int firstDiagnostic = diagnostics.size();
        private final int published;

        private boolean finished;

        private Trial(final Trial parent) {
            this.parent = parent;
            // An inner commit belongs to the enclosing alternative until that alternative commits.
            this.published = parent == null ? firstDiagnostic : parent.published;
        }

        /** Keeps progress and diagnostics, subject to any enclosing trial. */
        public void commit() {
            finish();
        }

        @Override
        public void close() {
            if (!finished) {
                finish();
                offset = start;
                // A trial can only append diagnostics, so rollback truncates its private suffix.
                diagnostics.subList(firstDiagnostic, diagnostics.size()).clear();
            }
        }

        private void finish() {
            if (active != this) {
                throw new IllegalStateException("Cursor trials must finish in reverse opening order");
            }
            active = parent;
            finished = true;
        }
    }
}
