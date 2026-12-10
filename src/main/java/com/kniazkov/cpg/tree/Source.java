/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/**
 * A source of source code.
 */
public interface Source {

    /**
     * Returns the source code covered by the given fragment as a string.
     *
     * @param fragment the fragment to extract
     * @return the source code of the fragment
     */
    String text(Fragment fragment);
}
