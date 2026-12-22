/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.tree.Diagnostic;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DirectiveRecoveryIT extends CliTestSupport {
    @Test
    void packagedCliPreservesTheSameAnalysisWithAndWithoutExports() throws Exception {
        Files.createDirectory(temp.resolve("src"));
        final var source = temp.resolve(DirectiveRecoveryTest.SOURCE_NAME);
        for (final var severity : List.of(Diagnostic.Severity.ERROR, Diagnostic.Severity.WARNING)) {
            final boolean error = severity == Diagnostic.Severity.ERROR;
            Files.writeString(source, error ? DirectiveRecoveryTest.SOURCE : DirectiveRecoveryTest.SOURCE.replace("#error MSG", "#warning MSG"));
            final var plain = run("--language", "cpp03", DirectiveRecoveryTest.SOURCE_NAME);
            final var json = run("--language", "cpp03", DirectiveRecoveryTest.SOURCE_NAME, "--json", "only.json");
            final var both = run("--language", "cpp03", DirectiveRecoveryTest.SOURCE_NAME, "--json", "graph.json", "--svg", "graph.svg");
            assertEquals(error ? 1 : 0, plain.status(), plain.error());
            assertEquals(plain, json);
            assertEquals(plain, both);
            assertEquals("device.dsl:43:1 (physical src/kernel.cpp:6:1): " + severity + " preprocessing."
                + (error ? "errorDirective" : "warningDirective") + " MSG", both.error().strip());
            for (final String filename : List.of("only.json", "graph.json")) {
                DirectiveRecoveryTest.assertControlGraph(GraphDeserializer.deserializeOrThrow(
                    Files.readString(temp.resolve(filename))), severity);
            }
            final var svg = new SvgDocument(temp.resolve("graph.svg"));
            svg.one("function", "name: twice");
            svg.one("function", "name: run");
            assertTrue(svg.connects(svg.one("namedCall", "name: twice"), svg.one("function", "name: twice"), "CALLS"));
        }
    }

    @Test
    void sourceReadAndExportWriteFailuresReturnTwoRatherThanTheAnalysisStatus() throws Exception {
        final var missing = run("--language", "cpp03", "missing.cpp", "--json", "missing.json");
        assertEquals(2, missing.status(), missing.error());
        assertTrue(missing.error().contains("Source not found: missing.cpp"), missing.error());
        assertFalse(Files.exists(temp.resolve("missing.json")));

        Files.createDirectory(temp.resolve("src"));
        Files.writeString(temp.resolve(DirectiveRecoveryTest.SOURCE_NAME), DirectiveRecoveryTest.SOURCE);
        Files.createDirectory(temp.resolve("not-a-file"));
        final var failedWrite = run("--language", "cpp03", DirectiveRecoveryTest.SOURCE_NAME, "--json", "not-a-file");
        assertEquals(2, failedWrite.status(), failedWrite.error());
        assertTrue(failedWrite.error().contains("preprocessing.errorDirective MSG"), failedWrite.error());
        assertTrue(failedWrite.error().lines().anyMatch(line -> line.startsWith("cpg:") && line.contains("not-a-file")));
    }
}
