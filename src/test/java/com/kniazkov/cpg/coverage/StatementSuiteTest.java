/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectPackage;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.discovery.ClassNameFilter;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.TagFilter;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;

@Tag("spec-suite")
class StatementSuiteTest {

    @Test
    void runsPublishedStatementGroups() throws Exception {
        final var request = LauncherDiscoveryRequestBuilder.request()
            .selectors(selectPackage("com.kniazkov.cpg"))
            .filters(ClassNameFilter.includeClassNamePatterns(".*"),
                TagFilter.includeTags("spec-statement"),
                TagFilter.excludeTags("spec-fixture"))
            .build();
        final var output = new PrintWriter(System.out, true);
        final var result = execute(request, StatementCatalog.inventory(), output);
        final Path path = Path.of("target", "statement-coverage.json");
        Files.createDirectories(path.getParent());
        Files.writeString(path, result.coverage().json());
        final var summary = result.summary();
        if (summary.getTotalFailureCount() != 0) {
            summary.printFailuresTo(output);
        }
        assertEquals(0, summary.getTotalFailureCount(), "Specification statement suite failures");
    }

    static SuiteRun execute(
        final LauncherDiscoveryRequest request, final Map<String, StatementCatalog.Corpus> inventory,
        final PrintWriter output
    ) {
        final var launcher = LauncherFactory.create();
        final var plan = launcher.discover(request);
        final var classes = plan.getRoots().stream()
            .flatMap(root -> plan.getDescendants(root).stream())
            .flatMap(id -> id.getSource().stream())
            .filter(ClassSource.class::isInstance)
            .map(ClassSource.class::cast)
            .map(ClassSource::getJavaClass)
            .distinct()
            .toList();
        final var groups = StatementValidator.validate(classes, StatementCatalog.titles(inventory));
        if (groups.isEmpty()) {
            output.println("No specification statement groups selected.");
        }
        final var listener = new SummaryGeneratingListener();
        final var outcomes = new StatementOutcomes();
        launcher.execute(plan, listener, outcomes);
        final var coverage = new StatementCoverage(inventory, groups, outcomes.count(plan));
        coverage.print(output);
        listener.getSummary().printTo(output);
        output.flush();
        return new SuiteRun(listener.getSummary(), coverage);
    }

    record SuiteRun(TestExecutionSummary summary, StatementCoverage coverage) {
    }
}
