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
import java.nio.file.AccessDeniedException;
import java.nio.file.Path;
import java.util.Optional;

/** Resolves a literal header name without parsing or substituting the header. */
final class IncludeResolver {

    private IncludeResolver() {
    }

    static Lookup resolve(final SourceProvider provider, final String entryPath, final TranslationUnitOptions options,
                          final String header, final boolean quoted, final boolean writtenLiteral) {
        try {
            final Path name = Path.of(header);
            if (name.isAbsolute()) {
                // Use the written spelling exactly. Never read or search the absolute spelling itself.
                final String target = writtenLiteral ? options.absoluteIncludes().get(header) : null;
                if (target == null) {
                    return new Lookup(null, "preprocessing.invalidInclude");
                }
                final var mapped = read(provider, target);
                return mapped == null ? new Lookup(null, "preprocessing.includeNotFound") : mapped;
            }
            final Path relative = name.normalize();
            // A literal cannot replace the search directory or walk outside it lexically.
            // The configured provider still owns real resource and filesystem policy.
            if (name.getRoot() != null || relative.toString().isEmpty() || relative.startsWith("..")) {
                return new Lookup(null, "preprocessing.invalidInclude");
            }
            if (quoted) {
                final Path directory = localDirectory(entryPath, options);
                if (directory != null) {
                    final var local = read(provider, directory.resolve(relative));
                    if (local != null) {
                        return local;
                    }
                }
            }
            for (final Path directory : options.includeDirectories()) {
                final var resolved = read(provider, options.workingDirectory().resolve(directory).resolve(relative));
                if (resolved != null) {
                    return resolved;
                }
            }
            return new Lookup(null, "preprocessing.includeNotFound");
        } catch (final InvalidPathException invalid) {
            return new Lookup(null, "preprocessing.invalidInclude");
        }
    }

    static boolean isQuotedSelfCandidate(final String entryPath, final TranslationUnitOptions options,
                                         final String header) {
        try {
            final Path name = Path.of(header);
            final Path relative = name.normalize();
            final Path directory = localDirectory(entryPath, options);
            // Prove self only for the first quoted candidate, without looking past an unknown resource.
            return directory != null && name.getRoot() == null && !relative.toString().isEmpty()
                && !relative.startsWith("..") && directory.resolve(relative).toString().equals(entryPath);
        } catch (final InvalidPathException invalid) {
            return false;
        }
    }

    private static Path localDirectory(final String entryPath, final TranslationUnitOptions options) {
        if (entryPath.isEmpty()) {
            // Anonymous text has no implicit current directory: only an explicit working base counts.
            return options.workingDirectory().toString().isEmpty() ? null : options.workingDirectory();
        }
        final Path parent = Path.of(entryPath).getParent();
        return parent == null ? Path.of("") : parent;
    }

    private static Lookup read(final SourceProvider provider, final Path candidate) {
        return read(provider, candidate.toString());
    }

    private static Lookup read(final SourceProvider provider, final String path) {
        try {
            final Optional<StringSource> source = provider.read(path);
            return source.map(item -> new Lookup(item, null, path, null)).orElse(null);
        } catch (final AccessDeniedException denied) {
            return new Lookup(null, "preprocessing.includeAccessDenied", path, "accessDenied");
        } catch (final IOException unreadable) {
            // An unreadable candidate is not a miss. Do not silently select a later resource.
            return new Lookup(null, "preprocessing.includeReadFailed", path, "readError");
        }
    }

    record Lookup(StringSource source, String issue, String candidate, String failureKind) {
        Lookup(final StringSource source, final String issue) {
            this(source, issue, null, null);
        }

        String resolvedName() {
            return source == null ? null : source.name();
        }
    }
}
