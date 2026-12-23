/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.8/2", title = "Undefined Header-Name Content")
class CppUndefinedHeaderNameStatementTest {
    @Test
    void everyUndefinedWrittenSequenceIsOneHeaderTokenButRejectedBeforeProviderAccess() throws Exception {
        final var names = new ArrayList<String>();
        final var reasons = new ArrayList<String>();
        for (final String sequence : List.of("'", "\\", "/*", "//")) {
            for (final String opener : List.of("<", "\"")) {
                names.add(opener + "a" + sequence + "b.h" + (opener.equals("<") ? ">" : "\""));
                reasons.add(sequence);
            }
        }
        names.add("<a\"b.h>");
        reasons.add("\"");
        final String text = String.join("", names.stream().map(n -> "#include " + n + "\n").toList())
            + "#include <cstddef>\nint tail() { return 3; }\n";
        final var source = new StringSource("src/main.cpp", text);
        final var headers = PreprocessingLexer.lex(source).stream()
            .filter(t -> t.kind() == PreprocessingLexer.Kind.HEADER_NAME).toList();
        assertEquals(names.size() + 1, headers.size());
        for (int i = 0; i < names.size(); i++) {
            final var header = headers.get(i);
            assertEquals(names.get(i), header.spelling());
            assertEquals(names.get(i), source.text(header.fragment()));
            assertEquals(i + 1, header.fragment().begin().line());
            assertEquals(10, header.fragment().begin().column());
        }
        final var requests = new ArrayList<String>();
        // A recording provider distinguishes rejection before lookup from an ordinary missing header.
        final var original = CppHeaderNameStatementTest.parse(text, requests, Map.of("sdk/cstddef", "int marker();"), 256);
        assertEquals(List.of("sdk/cstddef"), requests);
        for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
            final var findings = DiagnosticCollector.collect(graph);
            assertEquals(names.size(), findings.size());
            final var directives = CppHeaderNameStatementTest.includes(graph);
            assertEquals(names.size() + 1, directives.size());
            for (int i = 0; i < names.size(); i++) {
                final var d = directives.get(i);
                final var finding = findings.get(i);
                assertEquals(DirectiveOccurrence.Outcome.INVALID_INCLUDE, d.outcome());
                assertEquals(names.get(i), graph.property(d, DirectiveOccurrence.INCLUDE_HEADER_SPELLING).orElseThrow());
                assertEquals(names.get(i), graph.property(d, DirectiveOccurrence.INCLUDE_OPERAND_SPELLING).orElseThrow());
                assertTrue(graph.property(d, DirectiveOccurrence.INCLUDE_ENTRY_PATH).isEmpty());
                assertEquals("preprocessing.invalidInclude", finding.code());
                assertEquals(List.of("undefinedHeaderContent", reasons.get(i), names.get(i)), finding.parameters());
                assertEquals(Diagnostic.Phase.PREPROCESSING, finding.phase());
                assertEquals(Diagnostic.Severity.ERROR, finding.severity());
                final var range = finding.fragment().orElseThrow();
                assertEquals(i + 1, range.begin().line());
                assertEquals(1, range.begin().column());
                assertEquals("#include " + names.get(i), text.substring(range.begin().offset(), range.end().offset()));
            }
            assertEquals(List.of("marker", "tail"), assertInstanceOf(TranslationUnit.class, graph.root()).functions().stream()
                .map(Function::name).toList());
            assertEquals(3, DirectiveLifecycleChecks.value(graph, "tail").value());
        }
    }

    @Test
    void inactiveNamesAndDepthZeroNeverReadButWrittenUndefinedContentRemainsDiagnosable() throws Exception {
        final String text = "#if 0\n#include <a/*b.h>\n#endif\n#include <a//b.h>\n#include <cstddef>\n"
            + "int tail() { return 3; }\n";
        final var requests = new ArrayList<String>();
        final var original = CppHeaderNameStatementTest.parse(text, requests, Map.of("sdk/cstddef", "int marker();"), 0);
        assertTrue(requests.isEmpty());
        final var graph = DirectiveLifecycleChecks.roundTrip(original);
        final var findings = DiagnosticCollector.collect(graph);
        assertEquals(1, findings.size());
        assertEquals(4, findings.getFirst().fragment().orElseThrow().begin().line());
        assertEquals(List.of("undefinedHeaderContent", "//", "<a//b.h>"), findings.getFirst().parameters());
        assertEquals(List.of(DirectiveOccurrence.Outcome.INVALID_INCLUDE, DirectiveOccurrence.Outcome.INCLUDE_SKIPPED_BY_CONFIGURATION),
            CppHeaderNameStatementTest.includes(graph).stream().map(DirectiveOccurrence::outcome).toList());
        assertEquals(3, DirectiveLifecycleChecks.value(graph, "tail").value());
    }

    @Test
    void computedQuotedNamesKeepEstablishedVerbatimMappingRatherThanReplayingPhaseThree() throws Exception {
        final String text = "#define BACK \"dir\\\\file.h\"\n#include BACK\n#include \"dir\\\\file.h\"\nint tail();\n";
        final var source = new StringSource("src/main.cpp", text);
        final var written = PreprocessingLexer.lex(source).stream().filter(t -> t.spelling().equals("\"dir\\\\file.h\"")).toList();
        assertEquals(List.of(PreprocessingLexer.Kind.STRING_LITERAL, PreprocessingLexer.Kind.HEADER_NAME),
            written.stream().map(PreprocessingLexer.Token::kind).toList());
        final var requests = new ArrayList<String>();
        final var original = CppHeaderNameStatementTest.parse(text, requests, Map.of("src/dir\\\\file.h", "int marker();"), 256);
        assertEquals(List.of("src/dir\\\\file.h"), requests);
        for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
            final var includes = CppHeaderNameStatementTest.includes(graph);
            assertEquals(List.of(DirectiveOccurrence.Outcome.INCLUDE_RESOLVED, DirectiveOccurrence.Outcome.INVALID_INCLUDE),
                includes.stream().map(DirectiveOccurrence::outcome).toList());
            final var macro = CppFunctionMacroExpansionStatementTest.only(graph, includes.getFirst(), Relation.HAS_MACRO_EXPANSION);
            final var token = CppFunctionMacroExpansionStatementTest.only(graph, macro, Relation.HAS_MACRO_TOKEN);
            assertEquals("\"dir\\\\file.h\"", DirectiveLifecycleChecks.name(graph, token));
            final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
            assertEquals(written.getFirst().fragment().begin(), origin.fragment().orElseThrow().begin());
            assertEquals(written.getFirst().fragment().end(), origin.fragment().orElseThrow().end());
            final var findings = DiagnosticCollector.collect(graph);
            assertEquals(1, findings.size());
            assertEquals(3, findings.getFirst().fragment().orElseThrow().begin().line());
            assertEquals(List.of("undefinedHeaderContent", "\\", "\"dir\\\\file.h\""), findings.getFirst().parameters());
            assertEquals(List.of("marker", "tail"), assertInstanceOf(TranslationUnit.class, graph.root()).functions().stream()
                .map(Function::name).toList());
        }
    }
}
