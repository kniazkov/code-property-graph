/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

class PreprocessingMessagesCliIT extends CliTestSupport {
    @Test
    void errorsAffectExitCodeButBothRunsExportTheGraph() throws Exception {
        for (final boolean includeError : List.of(false, true)) {
            final String error = includeError ? "#error MSG unavailable\n" : "";
            Files.writeString(temp.resolve("directives.cpp"), error
                + "#warning keep going\n#pragma ascend custom\nint f() { return 1; }\n");
            final var result = run("--language", "cpp03", "directives.cpp", "--json", "out.json");
            assertEquals(includeError ? 1 : 0, result.status(), result.error());
            assertTrue(result.error().contains("WARNING preprocessing.warningDirective keep going"));
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("out.json")));
            final var directives = graph.edges(graph.root()).stream()
                .filter(edge -> edge.relation() == Relation.HAS_DIRECTIVE)
                .map(edge -> (DirectiveOccurrence) edge.node())
                .sorted(Comparator.comparingInt(item -> item.range().begin().offset())).toList();
            assertEquals(includeError ? List.of("reportedError", "reportedWarning", "ignoredPragma")
                    : List.of("reportedWarning", "ignoredPragma"),
                directives.stream().map(item -> graph.property(item, DirectiveOccurrence.OUTCOME).orElseThrow()).toList());
            assertEquals("ascend", graph.property(directives.getLast(), DirectiveOccurrence.PRAGMA_NAME).orElseThrow());
            final var reports = DiagnosticCollector.findings(graph);
            assertEquals(includeError ? 2 : 1, reports.size());
            if (includeError) {
                assertEquals(List.of("MSG unavailable"), reports.getFirst().diagnostic().parameters());
                assertEquals(Diagnostic.Severity.ERROR, reports.getFirst().diagnostic().severity());
                assertEquals(List.of(directives.getFirst()), reports.getFirst().anchors());
            }
            assertEquals("f", ((TranslationUnit) graph.root()).functions().getFirst().name());
        }
    }
}
