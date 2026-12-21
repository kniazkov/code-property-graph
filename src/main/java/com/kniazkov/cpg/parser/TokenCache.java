/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.tree.StringSource;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiFunction;

/** Shares immutable lexer results within one parse run. */
final class TokenCache<R> {

    private final ConcurrentMap<Key, R> results = new ConcurrentHashMap<>();
    private final ReentrantReadWriteLock lifecycle = new ReentrantReadWriteLock();
    private final BiFunction<Language, StringSource, R> lex;
    private boolean closed;

    TokenCache(final BiFunction<Language, StringSource, R> lex) {
        this.lex = Objects.requireNonNull(lex, "lex");
    }

    /**
     * Equal versions share the first successful snapshot's fragments, including diagnostics.
     * Loading and translation-unit-specific processing must happen outside this cache.
     */
    R get(final Language language, final StringSource source) {
        final var lock = lifecycle.readLock();
        lock.lock();
        try {
            if (closed) {
                throw new IllegalStateException("Token cache has finished");
            }
            // Providers can return a new object on every read; the full text distinguishes
            // revisions without relying on object identity or a potentially colliding hash.
            final var key = new Key(Objects.requireNonNull(language, "language"), source.name(), source.identity(), source.text());
            return results.computeIfAbsent(key, version ->
                Objects.requireNonNull(lex.apply(version.language(), source), "lexer result"));
        } finally {
            lock.unlock();
        }
    }

    void finish() {
        final var lock = lifecycle.writeLock();
        lock.lock();
        try {
            // Once cleared, even a stale context cannot retain any new token results.
            closed = true;
            results.clear();
        } finally {
            lock.unlock();
        }
    }

    private record Key(Language language, String name, String identity, String text) {
    }
}
