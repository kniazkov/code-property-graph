/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/1", title = "Identical Replacement Lists")
class CppMacroReplacementIdentityStatementTest {
    @Test
    void identicalDefinitionsAndTheirExpandedTokenSeparationAreObservable() throws Exception {
        final var source = new StringSource("identity.cpp", """
            #define X 1
            #define X 1
            #define F(x) x + 2
            #define F(x) x   +   2
            #define STR(x) #x
            #define SPELL(x) STR(x)
            int x() { return X; }
            void same() { log(SPELL(F(1))); }
            #define F(x) x+ 2
            void changed() { log(SPELL(F(1))); }
            """);
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            assertEquals(1, DirectiveLifecycleChecks.value(graph, "x").value());
            final var diagnostics = com.kniazkov.cpg.analysis.DiagnosticCollector.collect(graph);
            assertEquals(1, diagnostics.size());
            assertEquals(Diagnostic.Severity.WARNING, diagnostics.getFirst().severity());
            assertEquals(9, diagnostics.getFirst().fragment().orElseThrow().begin().line());
            final var strings = graph.nodes().stream().filter(com.kniazkov.cpg.tree.StringLiteral.class::isInstance)
                .map(com.kniazkov.cpg.tree.StringLiteral.class::cast)
                .sorted(java.util.Comparator.comparingInt(n -> n.fragment().orElseThrow().begin().line()))
                .map(com.kniazkov.cpg.tree.StringLiteral::value).toList();
            assertEquals(List.of("1 + 2", "1+ 2"), strings);
        }
    }

    @Test
    void comparesPreExpansionSpellingOrderCountAndGapPositions() {
        final var text = "#define VALUE 1 + 2\n#define VALUE   1/*gap*/+    2\n"
            + "#define VALUE 1+ 2\n#define VALUE 01+ 2\n#define VALUE 2+ 01\n#define VALUE 2\n";
        final var result = CppPreprocessor.scan(new StringSource(text));
        assertEquals(List.of(3, 4, 5, 6), result.reports().stream()
            .map(item -> item.occurrence().range().begin().line()).toList());
        assertEquals(List.of(Diagnostic.Severity.WARNING, Diagnostic.Severity.WARNING,
            Diagnostic.Severity.WARNING, Diagnostic.Severity.WARNING),
            result.reports().stream().map(item -> item.diagnostic().severity()).toList());
        assertEquals("2", result.macros().get("VALUE").tokens().getFirst().spelling());
    }
}
