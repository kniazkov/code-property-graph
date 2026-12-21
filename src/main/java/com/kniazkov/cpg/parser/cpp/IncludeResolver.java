/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.StringSource;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;

/** Resolves a literal header name without parsing or substituting the header. */
final class IncludeResolver {

    private IncludeResolver() {
    }

    static Lookup resolve(final SourceProvider provider, final StringSource source, final TranslationUnitOptions options,
                          final String header, final boolean quoted) {
        try {
            final Path name = Path.of(header);
            final Path relative = name.normalize();
            // A literal cannot replace the search directory or walk outside it lexically.
            // The configured provider still owns real resource and filesystem policy.
            if (name.getRoot() != null || relative.toString().isEmpty() || relative.startsWith("..")) {
                return new Lookup(null, "preprocessing.invalidInclude");
            }
            if (quoted) {
                final Path directory = localDirectory(source, options);
                if (directory != null) {
                    final var local = read(provider, directory.resolve(name));
                    if (local.isPresent()) {
                        return new Lookup(local.orElseThrow(), null);
                    }
                }
            }
            for (final Path directory : options.includeDirectories()) {
                final var resolved = read(provider, options.workingDirectory().resolve(directory).resolve(name));
                if (resolved.isPresent()) {
                    return new Lookup(resolved.orElseThrow(), null);
                }
            }
            return new Lookup(null, "preprocessing.includeNotFound");
        } catch (final InvalidPathException invalid) {
            return new Lookup(null, "preprocessing.invalidInclude");
        } catch (final IOException unreadable) {
            // An unreadable candidate is not a miss. Do not silently select a later resource.
            return new Lookup(null, "preprocessing.includeReadFailed");
        }
    }

    private static Path localDirectory(final StringSource source, final TranslationUnitOptions options) {
        if (source.name().isEmpty()) {
            // Anonymous text has no implicit current directory: only an explicit working base counts.
            return options.workingDirectory().toString().isEmpty() ? null : options.workingDirectory();
        }
        final Path parent = Path.of(source.name()).getParent();
        return parent == null ? Path.of("") : parent;
    }

    private static Optional<StringSource> read(final SourceProvider provider, final Path candidate) throws IOException {
        return provider.read(candidate.toString());
    }

    record Lookup(StringSource source, String issue) {
        String resolvedName() {
            return source == null ? null : source.name();
        }
    }
}
