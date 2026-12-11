/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import static com.kniazkov.cpg.coverage.StatementCoverage.Status.FULL;
import static com.kniazkov.cpg.coverage.StatementCoverage.Status.PARTIAL;
import static com.kniazkov.cpg.coverage.StatementCoverage.Status.UNCOVERED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import com.kniazkov.json.Json;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.platform.launcher.TagFilter;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;

class StatementCoverageTest {

    private static final String CORPUS = "cpp/03";

    @Test
    void classSuccessDoesNotHideFailuresOrSkippedNestedTests() throws Exception {
        final var inventory = Map.of(CORPUS, new StatementCatalog.Corpus(
            Map.ofEntries(
                Map.entry("5/1", "Full"),
                Map.entry("5/2", "Missing requirement"),
                Map.entry("5/3", "Disabled"),
                Map.entry("5/4", "Pass and failure"),
                Map.entry("5/5", "Pass and disabled subtree"),
                Map.entry("5/6", "No group"),
                Map.entry("5/7", "Before all failure"),
                Map.entry("17/1", "Library with no scenario"),
                Map.entry("17/2", "Dynamic"),
                Map.entry("17/3", "Aborted")
            ), Set.of("1.3.2", "17/4")
        ));
        final var request = LauncherDiscoveryRequestBuilder.request()
            .selectors(List.of(selectClass(Full.class), selectClass(Missing.class),
                selectClass(DisabledGroup.class), selectClass(Failing.class),
                selectClass(SkippedNestedGroup.class), selectClass(FailedContainer.class),
                selectClass(Empty.class), selectClass(Dynamic.class), selectClass(Aborted.class)))
            .filters(TagFilter.includeTags("spec-fixture"))
            .build();
        final var output = new StringWriter();
        final var result = StatementSuiteTest.execute(request, inventory, new PrintWriter(output));
        final var report = result.coverage();

        assertEquals(10, report.rows().size());
        assertEquals(FULL, row(report, "5/1").status());
        assertEquals(2, row(report, "5/1").counts().passed());
        assertEquals(PARTIAL, row(report, "5/2").status());
        assertEquals(UNCOVERED, row(report, "5/3").status());
        assertEquals(PARTIAL, row(report, "5/4").status());
        assertEquals(1, row(report, "5/4").counts().failed());
        assertEquals(PARTIAL, row(report, "5/5").status());
        assertEquals(1, row(report, "5/5").counts().notRun());
        assertEquals(1, row(report, "5/5").counts().incompleteContainers());
        assertEquals(UNCOVERED, row(report, "5/6").status());
        assertFalse(row(report, "5/6").hasGroup());
        assertEquals(UNCOVERED, row(report, "5/7").status());
        assertEquals(UNCOVERED, row(report, "17/1").status());
        assertEquals(PARTIAL, row(report, "17/2").status());
        assertEquals(1, row(report, "17/2").counts().failed());
        assertEquals(PARTIAL, row(report, "17/3").status());
        assertEquals(1, row(report, "17/3").counts().aborted());

        assertEquals(1, output.toString().lines()
            .filter("  Missing: Check the missing branch."::equals).count());
        final var summaries = Json.parse(report.json()).objectValueOrThrow()
            .element("summary").orElseThrow().objectValueOrThrow();
        final var total = summaries.element("total").orElseThrow().objectValueOrThrow();
        assertEquals(10, total.element("published").orElseThrow().intValueOrThrow());
        assertEquals(1, total.element("full").orElseThrow().intValueOrThrow());
        assertEquals(2, total.element("excluded").orElseThrow().intValueOrThrow());
        assertTrue(summaries.element("cpp/03/language").isPresent());
        assertTrue(summaries.element("cpp/03/library").isPresent());
        assertTrue(summaries.element("cpp/03/section/17").isPresent());
        assertEquals(3, result.summary().getTotalFailureCount());
    }

    @Test
    void noExecutionDoesNotCountCorpusExamplesAsCoverage() throws Exception {
        final var inventory = StatementCatalog.inventory();
        final var report = new StatementCoverage(inventory, List.of(), Map.of());
        final int published = inventory.get(CORPUS).titles().size();
        assertTrue(published > 0);
        assertEquals(published, report.rows().stream().filter(row -> CORPUS.equals(row.corpus())).count());
        assertTrue(report.rows().stream().allMatch(row -> row.status() == UNCOVERED));
        assertFalse(report.rows().stream().anyMatch(row -> row.hasGroup()));
    }

    private static StatementCoverage.Row row(final StatementCoverage report, final String id) {
        return report.rows().stream().filter(row -> row.id().equals(id)).findFirst().orElseThrow();
    }

    @Tag("spec-fixture")
    @Statement(corpus = CORPUS, id = "5/1", title = "Full")
    static class Full {
        @Test void first() { }
        @Test void second() { }
    }

    @Tag("spec-fixture")
    @Statement(corpus = CORPUS, id = "5/2", title = "Missing requirement",
        missing = "Check the missing branch.")
    static class Missing {
        @Test void first() { }
        @Test void second() { }
    }

    @Tag("spec-fixture")
    @Disabled
    @Statement(corpus = CORPUS, id = "5/3", title = "Disabled")
    static class DisabledGroup {
        @Test void neverRuns() { }
    }

    @Tag("spec-fixture")
    @Statement(corpus = CORPUS, id = "5/4", title = "Pass and failure")
    static class Failing {
        @Test void passes() { }
        @Test void fails() { throw new AssertionError("Intentional fixture failure"); }
    }

    @Tag("spec-fixture")
    @Statement(corpus = CORPUS, id = "5/5", title = "Pass and disabled subtree")
    static class SkippedNestedGroup {
        @Test void passes() { }

        @Nested
        @Disabled
        class Skipped {
            @Test void neverRuns() { }
        }
    }

    @Tag("spec-fixture")
    @Statement(corpus = CORPUS, id = "5/7", title = "Before all failure")
    static class FailedContainer {
        @BeforeAll static void fails() { throw new AssertionError("Intentional fixture failure"); }
        @Test void neverRuns() { }
    }

    @Tag("spec-fixture")
    @Statement(corpus = CORPUS, id = "17/1", title = "Library with no scenario")
    static class Empty {
    }

    @Tag("spec-fixture")
    @Statement(corpus = CORPUS, id = "17/2", title = "Dynamic")
    static class Dynamic {
        @TestFactory List<DynamicTest> scenarios() {
            return List.of(DynamicTest.dynamicTest("passes", () -> { }),
                DynamicTest.dynamicTest("fails", () -> { throw new AssertionError("Intentional fixture failure"); }));
        }
    }

    @Tag("spec-fixture")
    @Statement(corpus = CORPUS, id = "17/3", title = "Aborted")
    static class Aborted {
        @Test void passes() { }
        @Test void aborts() { assumeTrue(false); }
    }
}
