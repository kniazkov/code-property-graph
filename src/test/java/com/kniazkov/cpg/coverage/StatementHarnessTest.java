/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.platform.launcher.TagFilter;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;

@Tag("spec-suite")
class StatementHarnessTest {

    @Test
    void runsBothFixtureScenariosAndPrintsTheExactCorpusLabel() throws Exception {
        final var request = LauncherDiscoveryRequestBuilder.request()
            .selectors(selectClass(ExampleStatementFixture.class))
            .filters(TagFilter.includeTags("spec-fixture"))
            .build();
        final var log = new StringWriter();
        final var summary = StatementSuiteTest.execute(request,
            StatementCatalog.load(), new PrintWriter(log));

        assertEquals(2, summary.getTestsSucceededCount());
        final String output = log.toString();
        assertEquals(1, output.lines().filter("cpp/03:6.5.3/1 The for Statement"::equals).count());
        assertTrue(output.contains("Missing: Check the continue target."));
        assertTrue(output.contains("Missing: Check the initializer scope."));
        System.out.print("Statement harness smoke test (fixtures are not coverage):\n" + output);
    }
}
