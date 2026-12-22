/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.Outcome;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.5/1", title = "The #error Directive")
class CppErrorDirectiveStatementTest {
    @Test
    void sameTokenStaysWrittenInTheErrorButExpandsInOrdinaryCode() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse("#define MSG 7\n#error MSG\nint f() { return MSG; }");
            assertEquals(List.of("MSG"), DiagnosticCollector.collect(graph).getFirst().parameters());
            final var integer = graph.nodes().stream().filter(com.kniazkov.cpg.tree.IntegerLiteral.class::isInstance)
                .map(com.kniazkov.cpg.tree.IntegerLiteral.class::cast).findFirst().orElseThrow();
            assertEquals(7, integer.value());
        }
    }

    @Test
    void errorsRetainTheirOwnPositionsAndTokenSpellings() {
        final var source = new StringSource("messages.cpp",
            "#define MSG replacement\n#error MSG \t/* gap */ \"two   spaces\" x+y\r\n"
                + "%:error\nint tail() { return 7; }\n");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(source);
            final var occurrences = CppDirectiveStatementTest.occurrences(graph);
            assertEquals(List.of(Outcome.MACRO_DEFINED, Outcome.REPORTED_ERROR, Outcome.REPORTED_ERROR),
                occurrences.stream().map(item -> item.outcome()).toList());
            final var findings = DiagnosticCollector.findings(graph);
            assertEquals(2, findings.size());
            assertEquals(List.of("MSG \"two   spaces\" x+y"), findings.getFirst().diagnostic().parameters());
            assertEquals(List.of(""), findings.getLast().diagnostic().parameters());
            for (int index = 0; index < findings.size(); index++) {
                final var finding = findings.get(index);
                final var occurrence = occurrences.get(index + 1);
                assertEquals(List.of(occurrence), finding.anchors());
                assertEquals(Diagnostic.Phase.PREPROCESSING, finding.diagnostic().phase());
                assertEquals(Diagnostic.Severity.ERROR, finding.diagnostic().severity());
                assertEquals(occurrence.range(), finding.diagnostic().fragment().orElseThrow());
                assertEquals(index + 2, occurrence.range().begin().line());
            }
            assertEquals("%:error", source.text(occurrences.getLast().range()));
            assertEquals("tail", ((TranslationUnit) graph.root()).functions().getFirst().name());
        }
    }

    @Test
    void ordinaryProgramHasNoPreprocessingDiagnostic() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse("int f() { return 1; }");
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            assertEquals("f", ((TranslationUnit) graph.root()).functions().getFirst().name());
        }
    }
}
