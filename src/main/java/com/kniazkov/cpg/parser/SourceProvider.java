/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.tree.StringSource;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Reads source text using the path syntax of the backing resource store.
 *
 * <p>A parser may share one provider between parallel operations. Implementations must be
 * thread-safe and return immutable source snapshots. The caller chooses the candidate path;
 * the provider does not implement a language's include or import search order.</p>
 */
@FunctionalInterface
public interface SourceProvider {

    /**
     * Reads a resource, preserving its resolved name and original text.
     *
     * @param path a nonempty resource path in this provider's syntax
     * @return the source, including a source with zero characters, or empty if it does not exist
     * @throws IOException if the resource could not be read for a reason other than absence
     */
    Optional<StringSource> read(String path) throws IOException;

    /**
     * Takes a snapshot of resource paths and text. Paths are matched exactly; the provider
     * does not consult the working directory, resolve dot segments, or read files.
     *
     * @param contents resource paths and their original text
     * @return a thread-safe in-memory provider
     */
    static SourceProvider inMemory(final Map<String, String> contents) {
        final Map<String, StringSource> sources = new HashMap<>();
        contents.forEach((path, text) -> {
            final String name = SourceInputs.requirePath(path);
            // Keep one source per path, not per text; equal text may have different locations.
            sources.put(name, new StringSource(name, text));
        });
        final Map<String, StringSource> snapshot = Map.copyOf(sources);
        return path -> Optional.ofNullable(snapshot.get(SourceInputs.requirePath(path)));
    }
}
