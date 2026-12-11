/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectPackage;

import java.io.PrintWriter;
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
        final var summary = execute(request, StatementCatalog.load(), output);
        if (summary.getTotalFailureCount() != 0) {
            summary.printFailuresTo(output);
        }
        assertEquals(0, summary.getTotalFailureCount(), "Specification statement suite failures");
    }

    static TestExecutionSummary execute(
        final LauncherDiscoveryRequest request, final Map<String, Map<String, String>> catalogs,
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
        final var groups = StatementValidator.validate(classes, catalogs);
        if (groups.isEmpty()) {
            output.println("No specification statement groups selected.");
        }
        for (final var group : groups) {
            output.println(group.label());
            group.missing().forEach(requirement -> output.println("  Missing: " + requirement));
        }
        final var listener = new SummaryGeneratingListener();
        launcher.execute(plan, listener);
        listener.getSummary().printTo(output);
        output.flush();
        return listener.getSummary();
    }
}
