/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Objects;

/**
 * A source whose name and position information can be kept without its text.
 */
public final class MetadataSource implements Source {

    private final String name;

    /**
     * Creates a source without text.
     *
     * @param name the source name, or an empty string for an unnamed source
     */
    public MetadataSource(final String name) {
        this.name = Objects.requireNonNull(name, "name");
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String text(final Fragment fragment) {
        if (fragment.source() != this) {
            throw new IllegalArgumentException("fragment belongs to another source");
        }
        return "";
    }
}
