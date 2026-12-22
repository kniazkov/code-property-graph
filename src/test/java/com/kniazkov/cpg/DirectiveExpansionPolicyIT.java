/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DirectiveExpansionPolicyIT extends CliTestSupport {
    @Test
    void packagedCliExportsWrittenErrorAndExpandsAliasOnlyWithItsCurrentBinding() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #define MSG 7
            #define ALIAS MSG
            #if MSG
            #error MSG
            #endif
            #undef MSG
            #define MSG 9
            int value() { return ALIAS; }
            """);
        final var result = run("--language", "cpp03", "main.cpp", "--json", "directives.json");
        assertEquals(1, result.status());
        assertEquals("main.cpp:4:1: ERROR preprocessing.errorDirective MSG", result.error().strip());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("directives.json")));
        assertEquals("value", ((TranslationUnit) graph.root()).functions().getFirst().name());
        assertEquals(List.of(9), graph.nodes().stream().filter(IntegerLiteral.class::isInstance)
            .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
        final var report = DiagnosticCollector.findings(graph).getFirst();
        assertEquals(Diagnostic.Phase.PREPROCESSING, report.diagnostic().phase());
        assertEquals(List.of("MSG"), report.diagnostic().parameters());
        assertTrue(graph.edges(report.anchors().getFirst()).stream().anyMatch(e -> e.relation() == Relation.HAS_DIAGNOSTIC));
        final var expansion = graph.edges(graph.root()).stream().filter(e -> e.relation() == Relation.HAS_MACRO_EXPANSION)
            .findFirst().orElseThrow().node();
        assertEquals("ALIAS", graph.property(expansion, Properties.NAME).orElseThrow());
        assertEquals(8, expansion.fragment().orElseThrow().begin().line());
    }
}
