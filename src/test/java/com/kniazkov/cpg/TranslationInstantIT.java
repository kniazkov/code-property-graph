/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.StringLiteral;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TranslationInstantIT extends CliTestSupport {
    @Test
    void packagedCliUsesUtcAndEnglishInAFrenchProcessNearMidnight() throws Exception {
        final String log = "log(__DATE__, __TIME__); return __LINE__;";
        Files.writeString(temp.resolve("main.cpp"), "int before() { " + log + " }\n#include \"clock.h\"\nint after() { " + log + " }");
        Files.writeString(temp.resolve("clock.h"), "int inside() { " + log + " }");
        for (final var example : List.of(
            List.of("2003-01-02T03:04:05Z", "03:04:05", "Jan  2 2003"),
            List.of("2004-12-31T23:59:59Z", "23:59:59", "Dec 31 2004"),
            List.of("2005-01-01T00:00:00Z", "00:00:00", "Jan  1 2005"))) {
            final var result = launchJvm(null,
                List.of("-Duser.language=fr", "-Duser.country=FR", "-Duser.timezone=Pacific/Honolulu"),
                "--language", "cpp03", "--translation-instant", example.getFirst(), "main.cpp", "--json", "time.json");
            assertEquals(0, result.status(), result.error());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("time.json")));
            final var strings = graph.nodes().stream().filter(StringLiteral.class::isInstance).map(StringLiteral.class::cast)
                .map(StringLiteral::value).sorted().toList();
            assertEquals(List.of(example.get(1), example.get(1), example.get(1),
                example.get(2), example.get(2), example.get(2)), strings);
            assertEquals(List.of(1, 1, 3), graph.nodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
        }
    }

    @Test
    void rejectsInvalidInstantBeforeLoadingInputOrWritingOutput() throws Exception {
        final var result = run("--language", "cpp03", "--translation-instant", "yesterday",
            "no-source.cpp", "--json", "not-created.json");
        assertEquals(2, result.status());
        assertTrue(result.error().contains("--translation-instant requires an ISO-8601 instant"), result.error());
        assertFalse(Files.exists(temp.resolve("not-created.json")));
    }
}
