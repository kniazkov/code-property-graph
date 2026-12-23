/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticMessages;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class CppDiagnosticContractIT extends CliTestSupport {

    @Test
    void packagedCliEmitsOneStableReportAndPreservesPartialGraphForLocalizedReaders() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/contracts/DiagnosticDereference.cpp"),
            temp.resolve("DiagnosticDereference.cpp"));
        final var invalid = run("--language", "cpp03", "DiagnosticDereference.cpp", "--json", "invalid.json");
        assertEquals(1, invalid.status());
        assertEquals("DiagnosticDereference.cpp:1:18: ERROR type.invalidDereference INT", invalid.error().strip());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("invalid.json")));
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var expression = assertInstanceOf(Dereference.class,
            assertInstanceOf(Return.class, unit.functions().getFirst().body().statements().getLast()).expression().orElseThrow());
        final var findings = DiagnosticCollector.findings(graph);
        assertEquals(1, findings.size());
        assertEquals(List.of(expression), findings.getFirst().anchors());
        final var report = findings.getFirst().diagnostic();
        assertEquals(Diagnostic.Phase.SEMANTIC, report.phase());
        assertEquals(Diagnostic.Severity.ERROR, report.severity());
        assertEquals(DiagnosticCodes.INVALID_DEREFERENCE, report.code());
        assertEquals(List.of("INT"), report.parameters());
        assertEquals(new Position(1, 18, 17), report.fragment().orElseThrow().begin());
        assertEquals(new Position(1, 21, 20), report.fragment().orElseThrow().end());
        assertTrue(graph.edges(expression).stream().anyMatch(edge -> edge.relation() == Relation.HAS_DIAGNOSTIC
            && edge.node() == report));
        assertEquals("Cannot dereference an operand of type INT", DiagnosticMessages.forLocale(Locale.ENGLISH).format(report));
        assertEquals("Нельзя разыменовать операнд типа INT", DiagnosticMessages.forLocale(Locale.forLanguageTag("ru")).format(report));

        Files.writeString(temp.resolve("valid.cpp"), "int f(int *p) { return *p; }\n");
        final var valid = run("--language", "cpp03", "valid.cpp", "--json", "valid.json");
        assertEquals(0, valid.status());
        assertTrue(valid.error().isEmpty());
        assertTrue(DiagnosticCollector.collect(GraphDeserializer.deserializeOrThrow(
            Files.readString(temp.resolve("valid.json")))).isEmpty());
    }
}
