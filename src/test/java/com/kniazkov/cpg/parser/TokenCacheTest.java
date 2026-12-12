/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.StringSource;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class TokenCacheTest {

    @Test
    void workersLexOneVersionOnceAndAdvanceIndependently() throws Exception {
        final var computes = new AtomicInteger();
        final var cache = new TokenCache<CppLexer.Result>((language, source) -> {
            assertSame(Language.CPP03, language);
            computes.incrementAndGet();
            return CppLexer.lex(source);
        });
        final var start = new CyclicBarrier(2);
        final String text = "#define COUNT 3";
        try (var execution = new ParserExecution(configuration(SourceProvider.inMemory(Map.of())))) {
            execution.run(context -> {
                // Each worker has a distinct source object with the same resolved version.
                final var first = context.workers().submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return cache.get(Language.CPP03, new StringSource("shared.h", text));
                });
                final var second = context.workers().submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return cache.get(Language.CPP03, new StringSource("shared.h", text));
                });
                final var a = first.get(5, TimeUnit.SECONDS);
                final var b = second.get(5, TimeUnit.SECONDS);
                assertSame(a, b);
                assertEquals(1, computes.get());
                assertThrows(UnsupportedOperationException.class, () -> a.tokens().clear());

                final var left = new TokenCursor<>(a.tokens());
                final var right = new TokenCursor<>(b.tokens());
                assertEquals(Kind.HASH, left.advance().kind());
                assertEquals("define", left.advance().spelling());
                assertEquals("COUNT", left.advance().spelling());
                assertEquals("3", left.advance().spelling());
                final var end = left.advance();
                assertEquals(Kind.EOF, end.kind());
                assertSame(end, left.peek());
                assertSame(end, left.advance());
                assertSame(a.tokens().getFirst(), right.peek());
                return null;
            });
        } finally {
            cache.finish();
        }
    }

    @Test
    void versionUsesResolvedNameAndExactText() {
        final var cache = new TokenCache<CppLexer.Result>((mode, source) -> CppLexer.lex(source));
        final var original = new StringSource("shared.h", "Aa @");
        final var revision = new StringSource("shared.h", "BB @");
        // Colliding String hashes must not yield a stale lexical result.
        assertEquals(original.text().hashCode(), revision.text().hashCode());
        final var first = cache.get(Language.CPP03, original);
        final var changed = cache.get(Language.CPP03, revision);
        final var elsewhere = cache.get(Language.CPP03, new StringSource("other.h", original.text()));
        assertNotSame(first, changed);
        assertNotSame(first, elsewhere);
        assertEquals("Aa", first.tokens().getFirst().spelling());
        assertEquals("BB", changed.tokens().getFirst().spelling());
        assertSame(revision, changed.diagnostics().getFirst().fragment().source());
        assertEquals("other.h", elsewhere.tokens().getFirst().fragment().source().name());
        assertThrows(UnsupportedOperationException.class, () -> first.diagnostics().clear());
        cache.finish();
        assertThrows(IllegalStateException.class, () -> cache.get(Language.CPP03, original));
    }

    @Test
    void contextSharesTokensWithinButNotAcrossRuns() throws Exception {
        final var snapshot = new StringSource("shared.h", "int value;");
        final var provider = (SourceProvider) path -> Optional.of(snapshot);
        try (var execution = new ParserExecution(configuration(provider))) {
            final var oldContext = new AtomicReference<ParseContext>();
            final var first = execution.run(context -> {
                oldContext.set(context);
                final var start = new CyclicBarrier(2);
                final var left = context.workers().submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return context.tokensFromPath("shared.h").orElseThrow();
                });
                final var right = context.workers().submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return context.tokens(snapshot);
                });
                final var result = left.get(5, TimeUnit.SECONDS);
                assertSame(result, right.get(5, TimeUnit.SECONDS));

                final var cursor = context.tokenCursor(snapshot);
                final var independent = context.tokenCursor(snapshot);
                assertSame(result.tokens().getFirst(), cursor.advance());
                assertEquals("value", cursor.peek().spelling());
                assertSame(result.tokens().getFirst(), independent.peek());
                return result;
            });
            assertThrows(IllegalStateException.class, () -> oldContext.get().tokens(snapshot));
            final var second = execution.run(context -> context.tokens(snapshot));
            assertNotSame(first, second);
            assertEquals(first, second);
        }
    }

    @Test
    void missingOrFailedLoadsDoNotPoisonLaterReads() throws Exception {
        final var reads = new AtomicInteger();
        final var failed = new AtomicReference<ParseContext>();
        final SourceProvider provider = path -> switch (reads.getAndIncrement()) {
            case 0 -> throw new IOException("Read failed");
            case 1 -> Optional.empty();
            default -> Optional.of(new StringSource(path, "int ok;"));
        };
        try (var execution = new ParserExecution(configuration(provider))) {
            assertThrows(IOException.class, () -> execution.run(context -> {
                failed.set(context);
                context.tokens(new StringSource("other.h", "int beforeFailure;"));
                return context.tokensFromPath("shared.h");
            }));
            assertThrows(IllegalStateException.class, () ->
                failed.get().tokens(new StringSource("other.h", "int beforeFailure;")));
            execution.run(context -> {
                assertTrue(context.tokensFromPath("shared.h").isEmpty());
                final var found = context.tokensFromPath("shared.h").orElseThrow();
                assertEquals(List.of(Kind.INT, Kind.IDENTIFIER, Kind.SEMICOLON, Kind.EOF),
                    found.tokens().stream().map(token -> token.kind()).toList());
                assertSame(found, context.tokensFromPath("shared.h").orElseThrow());
                return null;
            });
        }
    }

    private static ParserConfiguration configuration(final SourceProvider provider) {
        return ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).maxWorkers(2).build();
    }
}
