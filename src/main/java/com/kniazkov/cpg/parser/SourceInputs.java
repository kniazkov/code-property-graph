/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.tree.StringSource;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/**
 * Creates parser inputs without assuming a filesystem, working directory, or language.
 */
public final class SourceInputs {

    private SourceInputs() {
    }

    /**
     * Uses the supplied text as an unnamed source.
     *
     * @param text the original source text
     * @return the source
     */
    public static StringSource fromText(final String text) {
        return new StringSource(text);
    }

    /**
     * Labels the supplied text without attempting to read that name as a path.
     *
     * @param name the source name
     * @param text the original source text
     * @return the source
     */
    public static StringSource fromText(final String name, final String text) {
        return new StringSource(name, text);
    }

    /**
     * Resolves one path using the supplied provider, retaining the provider's source identity.
     *
     * @param path the candidate resource path
     * @param provider the resource provider
     * @return the provider's source, or empty if no resource exists
     * @throws IOException if the provider could not read the resource
     */
    public static Optional<StringSource> fromPath(final String path, final SourceProvider provider)
        throws IOException {
        return Objects.requireNonNull(provider, "provider").read(requirePath(path));
    }

    static String requirePath(final String path) {
        if (Objects.requireNonNull(path, "path").isEmpty()) {
            // An unnamed string is valid, but there is no resource path to resolve.
            throw new IllegalArgumentException("Source path is empty");
        }
        return path;
    }
}
