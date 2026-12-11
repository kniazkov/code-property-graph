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
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Reads published titles using the shared specification corpus layout.
 */
final class StatementCatalog {

    private static final Path SPECIFICATIONS = Path.of("specifications");

    private StatementCatalog() {
    }

    static Map<String, Map<String, String>> load(final Path root) throws IOException, JsonException {
        return titles(inventory(root));
    }

    static Map<String, Corpus> inventory() throws IOException, JsonException {
        return inventory(SPECIFICATIONS);
    }

    static Map<String, Map<String, String>> titles(final Map<String, Corpus> inventory) {
        final Map<String, Map<String, String>> titles = new LinkedHashMap<>();
        inventory.forEach((id, corpus) -> titles.put(id, corpus.titles()));
        return Map.copyOf(titles);
    }

    private static Map<String, Corpus> inventory(final Path root) throws IOException, JsonException {
        final Map<String, Corpus> catalogs = new LinkedHashMap<>();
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

    private static Corpus readCorpus(final Path corpus, final Path manifest)
        throws IOException, JsonException {
        final Map<String, String> catalog = new LinkedHashMap<>();
        final Set<String> excluded = new LinkedHashSet<>();
        for (final String raw : Files.readAllLines(manifest)) {
            final String line = raw.startsWith("\uFEFF") ? raw.substring(1) : raw;
            if (line.isBlank()) {
                continue;
            }
            final JsonObject entry = Json.parse(line).objectValueOrThrow();
            final String status = get(entry, "status");
            final String id = get(entry, "paragraph");
            if ("excluded".equals(status)) {
                if (catalog.containsKey(id) || !excluded.add(id)) {
                    throw new IllegalArgumentException("Duplicate catalog locator " + id + " in " + corpus);
                }
                continue;
            }
            if (!"published".equals(status) && !"tested".equals(status)) {
                throw new IllegalArgumentException("Unknown corpus status for " + id + ": " + status);
            }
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
            if (excluded.contains(id) || catalog.putIfAbsent(id, title) != null) {
                throw new IllegalArgumentException("Duplicate catalog locator " + id + " in " + corpus);
            }
        }
        return new Corpus(Map.copyOf(catalog), Set.copyOf(excluded));
    }

    record Corpus(Map<String, String> titles, Set<String> excluded) {
    }

    private static String get(final JsonObject entry, final String key) {
        return entry.element(key).orElseThrow().stringValueOrThrow();
    }
}
