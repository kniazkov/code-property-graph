/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import com.kniazkov.json.Json;
import com.kniazkov.json.JsonObject;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Joins executable outcomes with the corpus inventory, including statements with no test group.
 */
final class StatementCoverage {

    private static final String CPP03 = "cpp/03";

    private final Map<String, StatementCatalog.Corpus> inventory;
    private final List<Row> rows;

    StatementCoverage(
        final Map<String, StatementCatalog.Corpus> inventory,
        final List<StatementValidator.Group> groups,
        final Map<Class<?>, StatementOutcomes.Counts> outcomes
    ) {
        this.inventory = inventory;
        final Map<Key, StatementValidator.Group> definitions = new HashMap<>();
        for (final var group : groups) {
            definitions.put(new Key(group.corpus(), group.id()), group);
        }
        final List<Row> rows = new ArrayList<>();
        inventory.forEach((corpus, catalog) -> catalog.titles().forEach((id, title) -> {
            final var group = definitions.get(new Key(corpus, id));
            final var counts = group == null ? StatementOutcomes.Counts.EMPTY
                : outcomes.getOrDefault(group.type(), StatementOutcomes.Counts.EMPTY);
            final List<String> missing = group == null ? List.of() : group.missing();
            final Status status;
            if (counts.passed() == 0) {
                status = Status.UNCOVERED;
            } else if (counts.hasGaps() || !missing.isEmpty()) {
                status = Status.PARTIAL;
            } else {
                status = Status.FULL;
            }
            rows.add(new Row(corpus, id, title, status, group != null, missing, counts));
        }));
        rows.sort(Comparator.comparing(Row::corpus).thenComparing(Row::id));
        this.rows = List.copyOf(rows);
    }

    List<Row> rows() {
        return rows;
    }

    void print(final PrintWriter out) {
        out.println("Specification coverage (full / published):");
        summary().forEach((key, value) -> {
            if (!key.contains("/section/")) {
                out.printf(Locale.ROOT, "%s: %d/%d (%.2f%%), partial=%d, uncovered=%d, excluded=%d%n",
                    key, value.full, value.published(), value.percentage(),
                    value.partial, value.uncovered, value.excluded);
            }
        });
        for (final Row row : rows) {
            if (row.hasGroup()) {
                out.println(row.corpus() + ":" + row.id() + " " + row.title() + ": " + row.status());
                row.missing().forEach(requirement -> out.println("  Missing: " + requirement));
            }
        }
        out.flush();
    }

    String json() {
        final JsonObject report = new JsonObject();
        final JsonObject summaries = report.createObject("summary");
        summary().forEach((key, value) -> {
            final JsonObject json = summaries.createObject(key);
            json.addNumber("published", value.published());
            json.addNumber("full", value.full);
            json.addNumber("partial", value.partial);
            json.addNumber("uncovered", value.uncovered);
            json.addNumber("excluded", value.excluded);
            json.addNumber("percent", value.percentage());
        });
        final var statements = report.createArray("statements");
        for (final Row row : rows) {
            final JsonObject json = statements.createObject();
            json.addString("corpus", row.corpus());
            json.addString("id", row.id());
            json.addString("title", row.title());
            json.addString("status", row.status().name());
            json.addBoolean("hasGroup", row.hasGroup());
            final var missing = json.createArray("missing");
            row.missing().forEach(missing::addString);
            final var counts = row.counts();
            json.addNumber("passed", counts.passed());
            json.addNumber("failed", counts.failed());
            json.addNumber("skipped", counts.skipped());
            json.addNumber("aborted", counts.aborted());
            json.addNumber("notRun", counts.notRun());
            json.addNumber("incompleteContainers", counts.incompleteContainers());
        }
        return Json.serialize(report, "  ") + System.lineSeparator();
    }

    private Map<String, Totals> summary() {
        final Map<String, Totals> totals = new TreeMap<>();
        totals.put("total", new Totals());
        for (final Row row : rows) {
            for (final String bucket : buckets(row.corpus(), row.id())) {
                totals.computeIfAbsent(bucket, ignored -> new Totals()).add(row.status());
            }
        }
        inventory.forEach((corpus, catalog) -> catalog.excluded().forEach(id -> {
            for (final String bucket : buckets(corpus, id)) {
                totals.computeIfAbsent(bucket, ignored -> new Totals()).excluded++;
            }
        }));
        return totals;
    }

    private static List<String> buckets(final String corpus, final String locator) {
        final String section = locator.split("/", 2)[0];
        final String sectionKey = corpus + "/section/" + section;
        if (!CPP03.equals(corpus)) {
            return List.of("total", corpus, sectionKey);
        }
        final String clause = section.split("\\.", 2)[0];
        final String division;
        if (clause.matches("[0-9]+")) {
            division = Integer.parseInt(clause) <= 16 ? "language" : "library";
        } else {
            division = "annex";
        }
        return List.of("total", corpus, corpus + "/" + division, sectionKey);
    }

    private record Key(String corpus, String id) {
    }

    enum Status {
        FULL, PARTIAL, UNCOVERED
    }

    record Row(String corpus, String id, String title, Status status, boolean hasGroup,
               List<String> missing, StatementOutcomes.Counts counts) {
    }

    private static final class Totals {

        private int full;
        private int partial;
        private int uncovered;
        private int excluded;

        void add(final Status status) {
            switch (status) {
                case FULL -> full++;
                case PARTIAL -> partial++;
                case UNCOVERED -> uncovered++;
            }
        }

        int published() {
            return full + partial + uncovered;
        }

        double percentage() {
            return published() == 0 ? 0 : 100.0 * full / published();
        }
    }
}
