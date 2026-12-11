/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/**
 * A supplier of source locations and, when available, their original text.
 */
public interface Source {

    /**
     * Returns the source name, or an empty string for an unnamed source.
     *
     * @return the name of the source
     */
    String name();

    /**
     * Returns the original text at this source's half-open fragment.
     *
     * <p>Offsets are UTF-16 indices. If this source has no text or the
     * fragment has zero length, returns an empty string.</p>
     *
     * @param fragment a fragment belonging to this source
     * @return the source code of the fragment
     * @throws IllegalArgumentException if the fragment belongs to another source
     */
    String text(Fragment fragment);
}
