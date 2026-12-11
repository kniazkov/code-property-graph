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
 * Reads published titles using the shared specification corpus layout.
 */
final class StatementCatalog {

    private static final Path SPECIFICATIONS = Path.of("specifications");

    private StatementCatalog() {
    }

    static Map<String, Map<String, String>> load() throws IOException, JsonException {
        return load(SPECIFICATIONS);
    }

    static Map<String, Map<String, String>> load(final Path root) throws IOException, JsonException {
        final Map<String, Map<String, String>> catalogs = new LinkedHashMap<>();
        try (var manifests = Files.find(root, 4, (path, attributes) ->
            attributes.isRegularFile() && path.endsWith("meta/paragraphs.jsonl")
                && root.relativize(path).getNameCount() == 4
        )) {
            for (final Path manifest : manifests.sorted().toList()) {
                final Path corpus = manifest.getParent().getParent();
                final Path relative = root.relativize(corpus);
                final String id = relative.getName(0) + "/" + relative.getName(1);
                catalogs.put(id, readCorpus(corpus, manifest));
            }
        }
        if (catalogs.isEmpty()) {
            throw new IllegalArgumentException("No specification corpora found under " + root);
        }
        return Map.copyOf(catalogs);
    }

    private static Map<String, String> readCorpus(final Path corpus, final Path manifest)
        throws IOException, JsonException {
        final Map<String, String> catalog = new LinkedHashMap<>();
        for (final String raw : Files.readAllLines(manifest)) {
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
            final Path file = corpus.resolve(get(entry, "file")).normalize();
            if (!file.getParent().equals(corpus.resolve("statements"))) {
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
                throw new IllegalArgumentException("Duplicate catalog locator " + id + " in " + corpus);
            }
        }
        return Map.copyOf(catalog);
    }

    private static String get(final JsonObject entry, final String key) {
        return entry.element(key).orElseThrow().stringValueOrThrow();
    }
}
