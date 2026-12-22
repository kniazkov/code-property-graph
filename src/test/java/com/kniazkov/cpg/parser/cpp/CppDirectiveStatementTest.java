/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.Outcome;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16/1", title = "Preprocessing Directives")
class CppDirectiveStatementTest {
    @Test
    void fileScopeDefineExpandsValueInOrdinaryCode() throws Exception {
        for (final String newline : List.of("\n", "\r\n")) {
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("value.cpp",
                    "#define VALUE 16" + newline + "int value() { return VALUE; }")));
                assertEquals(16, DirectiveLifecycleChecks.value(graph, "value").value());
                assertEquals(1, occurrences(graph).getFirst().range().begin().line());
                assertEquals(1, occurrences(graph).getFirst().range().end().line());
                DirectiveLifecycleChecks.assertBinding(graph, "value", "VALUE", 2, 1);
            }
        }
    }

    @Test
    void keepsTheOriginalExampleAndPhysicalCoordinatesAcrossJsonRoundTrip() throws Exception {
        final String text = "# /* empty */\n#vendor_hint fast\nint tail() { return 7; }\n";
        final var source = new StringSource("example.cpp", text);
        try (var parser = new Parser(Language.CPP03)) {
            final Graph graph = parser.parse(source);
            final Graph restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
            for (final Graph current : List.of(graph, restored)) {
                final var found = occurrences(current);
                assertEquals(List.of(Outcome.NO_EFFECT, Outcome.UNSUPPORTED_DIRECTIVE),
                    found.stream().map(DirectiveOccurrence::outcome).toList());
                assertEquals(0, found.getFirst().range().begin().offset());
                assertEquals(text.indexOf('\n'), found.getFirst().range().end().offset());
                assertEquals(2, found.getLast().range().begin().line());
                assertEquals(text.indexOf("\nint"), found.getLast().range().end().offset());
                final var error = DiagnosticCollector.collect(current).getFirst();
                assertEquals(Diagnostic.Phase.PREPROCESSING, error.phase());
                assertEquals(Diagnostic.Severity.ERROR, error.severity());
                assertEquals(List.of("vendor_hint"), error.parameters());
                assertEquals(2, error.fragment().orElseThrow().begin().column());
                assertEquals("tail", ((TranslationUnit) current.root()).functions().getFirst().name());
            }
            assertSame(source, occurrences(graph).getLast().range().source());
            assertTrue(occurrences(parser.parse("int next() { return 0; }")).isEmpty());
        }
    }

    @Test
    void recognizesAlternativeIntroducersOnlyAtLogicalLineStart() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse("%:vendor_hint??/\r\n fast\r\n??= /*skip*/\r\n"
                + "int f() { return 1 # 2; }\n// #ignored\n/* #ignored */\n");
            final var found = occurrences(graph);
            assertEquals(2, found.size());
            assertEquals("vendor_hint", found.getFirst().name());
            assertEquals(2, found.getFirst().range().end().line());
            assertEquals(Outcome.NO_EFFECT, found.getLast().outcome());
            assertEquals(3, found.getLast().range().begin().line());
        }
        final var literal = new StringSource("const char *x = \"#not_a_directive\";\n'#'\n");
        assertTrue(CppPreprocessor.scan(literal).occurrences().isEmpty());
    }

    static List<DirectiveOccurrence> occurrences(final Graph graph) {
        return graph.edges(graph.root()).stream().filter(edge -> edge.relation() == Relation.HAS_DIRECTIVE)
            .map(Edge::node).map(DirectiveOccurrence.class::cast)
            .sorted(Comparator.comparingInt(item -> item.range().begin().offset())).toList();
    }
}
