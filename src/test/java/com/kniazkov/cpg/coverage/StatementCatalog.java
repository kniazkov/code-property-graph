/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import com.kniazkov.json.Json;
import com.kniazkov.json.JsonException;
import com.kniazkov.json.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads published titles from the checked-in C++03 corpus.
 */
final class StatementCatalog {

    private static final Path CORPUS = Path.of("specifications", "cpp", "03");

    private StatementCatalog() {
    }

    static Map<String, String> load() throws IOException, JsonException {
        final Map<String, String> catalog = new LinkedHashMap<>();
        for (final String raw : Files.readAllLines(CORPUS.resolve("meta/paragraphs.jsonl"))) {
            final String line = raw.startsWith("\uFEFF") ? raw.substring(1) : raw;
            if (line.isBlank()) {
                continue;
            }
            final JsonObject entry = Json.parse(line).objectValueOrThrow();
            final String status = get(entry, "status");
            if (!"published".equals(status) && !"tested".equals(status)) {
                continue;
            }
            final String id = get(entry, "paragraph");
            final Path file = CORPUS.resolve(get(entry, "file")).normalize();
            if (!file.getParent().equals(CORPUS.resolve("statements"))) {
                throw new IllegalArgumentException("Invalid corpus statement path for " + id);
            }
            final String title;
            try (var lines = Files.lines(file)) {
                title = lines.map(lineText -> lineText.startsWith("\uFEFF")
                    ? lineText.substring(1) : lineText)
                    .filter(lineText -> lineText.startsWith("# "))
                    .map(lineText -> lineText.substring(2).strip())
                    .findFirst().orElseThrow(() ->
                        new IllegalArgumentException("Missing statement title for " + id));
            }
            if (catalog.putIfAbsent(id, title) != null) {
                throw new IllegalArgumentException("Duplicate catalog locator " + id);
            }
        }
        return Map.copyOf(catalog);
    }

    private static String get(final JsonObject entry, final String key) {
        return entry.element(key).orElseThrow().stringValueOrThrow();
    }
}
