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

import com.kniazkov.cpg.tree.StringSource;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class SourceInputsTest {

    @Test
    void createsUnnamedAndDistinctNamedSourcesWithoutReadingFiles() {
        final String text = "int x;\r\n";
        final var unnamed = SourceInputs.fromText(text);
        final var first = SourceInputs.fromText("one/x.cpp", text);
        final var second = SourceInputs.fromText("two/x.cpp", text);
        assertEquals("", unnamed.name());
        assertEquals("one/x.cpp", first.name());
        assertEquals("two/x.cpp", second.name());
        assertNotSame(first, second);
        assertEquals(text, unnamed.text());
        assertEquals(text, contents(first, text.length()));
        assertEquals(text, contents(second, text.length()));
        assertThrows(IllegalArgumentException.class, () -> first.text(second.fragment(0, 1)));
    }

    @Test
    void separatesAvailableEmptyTextMissingResourceAndReadFailure() throws Exception {
        final var provider = SourceProvider.inMemory(Map.of("empty.cpp", ""));
        final var source = SourceInputs.fromPath("empty.cpp", provider).orElseThrow();
        assertEquals("empty.cpp", source.name());
        assertEquals("", source.text());
        assertTrue(SourceInputs.fromPath("missing.cpp", provider).isEmpty());

        final var failure = new IOException("resource cannot be read");
        final SourceProvider unreadable = path -> { throw failure; };
        assertSame(failure, assertThrows(IOException.class,
            () -> SourceInputs.fromPath("unreadable.cpp", unreadable)));
    }

    @Test
    void providerPreservesResourceIdentityAndMatchesPathsExactly() throws Exception {
        final String text = "int x;";
        final var provider = SourceProvider.inMemory(Map.of("a/x.cpp", text, "b/x.cpp", text));
        final var first = SourceInputs.fromPath("a/x.cpp", provider).orElseThrow();
        final var second = SourceInputs.fromPath("b/x.cpp", provider).orElseThrow();
        assertEquals("a/x.cpp", first.name());
        assertEquals("b/x.cpp", second.name());
        assertNotSame(first, second);
        assertSame(first, SourceInputs.fromPath("a/x.cpp", provider).orElseThrow());
        assertTrue(SourceInputs.fromPath("a/./x.cpp", provider).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> SourceInputs.fromPath("", provider));

        final var resolved = new StringSource("archive/root/x.cpp", text);
        assertSame(resolved, SourceInputs.fromPath("x.cpp", path -> {
            assertEquals("x.cpp", path);
            return Optional.of(resolved);
        }).orElseThrow());
    }

    @Test
    void twoWorkersReadTheSameProviderSnapshot() throws Exception {
        final var resources = new HashMap<>(Map.of("a.cpp", "first", "b.cpp", "second"));
        final var provider = SourceProvider.inMemory(resources);
        resources.put("a.cpp", "changed");
        resources.remove("b.cpp");
        final var ready = new CyclicBarrier(2);

        try (var workers = Executors.newFixedThreadPool(2)) {
            final var a = workers.submit(() -> {
                ready.await(5, TimeUnit.SECONDS);
                return SourceInputs.fromPath("a.cpp", provider).orElseThrow();
            });
            final var b = workers.submit(() -> {
                ready.await(5, TimeUnit.SECONDS);
                return SourceInputs.fromPath("b.cpp", provider).orElseThrow();
            });
            assertEquals("first", a.get(5, TimeUnit.SECONDS).text());
            assertEquals("second", b.get(5, TimeUnit.SECONDS).text());
        }
    }

    private static String contents(final StringSource source, final int length) {
        return source.text(source.fragment(0, length));
    }
}
