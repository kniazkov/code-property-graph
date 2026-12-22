/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.InactiveCode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.1/6", title = "Order of Conditional Groups")
class CppConditionalGroupsStatementTest {

    @Test
    void firstTrueElifAloneDefinesTheMacroUsedAfterTheGroup() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("groups.cpp", """
                #if 0
                #define RESULT 0
                #elif 1
                #define RESULT 16
                #elif 1
                #define RESULT 1
                #else
                #define RESULT 2
                #endif
                int value() { return RESULT; }
                """)));
            assertEquals(16, DirectiveLifecycleChecks.value(graph, "value").value());
            DirectiveLifecycleChecks.assertBinding(graph, "value", "RESULT", 10, 4);
            assertEquals(List.of(4), DirectiveLifecycleChecks.definitionLines(graph, "RESULT"));
        }
    }

    @Test
    void selectsFirstTrueBranchAndRoundTripsInactivePhysicalRanges() throws Exception {
        final String text = "#if 0\r\n#error hidden\r\n#elif 1\r\nint live() { return 1; }\r\n"
            + "#else\r\nint other() { return 0; }\r\n#endif\r\n";
        final var source = new StringSource("groups.cpp", text);
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(source);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
            for (final var current : List.of(graph, restored)) {
                assertEquals(List.of("live"), functions(current));
                assertTrue(DiagnosticCollector.collect(current).isEmpty());
                final var inactive = inactive(current);
                assertEquals(List.of("0", "!(0) && !(1)"),
                    inactive.stream().map(item -> current.property(item, InactiveCode.CONDITION).orElseThrow()).toList());
                assertEquals(List.of(text.indexOf("#error"), text.indexOf("int other")),
                    inactive.stream().map(item -> item.range().begin().offset()).toList());
                assertEquals(List.of(text.indexOf("#elif"), text.indexOf("#endif")),
                    inactive.stream().map(item -> item.range().end().offset()).toList());
                assertEquals(List.of(2, 6), inactive.stream().map(item -> item.range().begin().line()).toList());
            }
        }
    }

    @Test
    void doesNotEvaluateUnneededBranchesOrRunTheirDirectives() {
        final var calls = new ArrayList<List<String>>();
        final var text = "#if 1\n#if 0\n#error hidden\n#w arning\n#pragma ignored\n"
            + "#else\nint nested() {}\n#endif\n#elif unsupported\n#if nested_unknown\n#define BAD 1\n#endif\n"
            + "#else\n#error late\n#endif\n#if 0\n#error noElse\n#endif\nint tail() {}\n";
        final var result = CppPreprocessor.scan(new StringSource(text), tokens -> {
            calls.add(tokens);
            return Optional.of(tokens.equals(List.of("1")));
        });
        assertEquals(List.of(List.of("1"), List.of("0"), List.of("0")), calls);
        assertTrue(result.reports().isEmpty());
        assertTrue(result.occurrences().stream().noneMatch(item ->
            List.of("error", "w", "pragma", "define").contains(item.name())));
        try (var parser = CppDeclarationTest.syntaxParser()) {
            assertEquals(List.of("nested", "tail"), functions(parser.parse(text)));
        }
    }

    @Test
    void recoversFromUnmatchedAndRepeatedBoundariesAndTrailingTokens() {
        final String text = "#else\n#elif 1\n#endif\n#if 0\nint removed() {}\n#else extra\n"
            + "#else\n#elif 1\n#endif extra\nint tail() {}\n#if 0\n#error hidden\n";
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(text);
            assertEquals(List.of("tail"), functions(graph));
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(List.of("unexpectedConditional", "unexpectedConditional", "unexpectedConditional",
                    "conditionalTrailingTokens", "duplicateElse", "elifAfterElse", "conditionalTrailingTokens",
                    "unclosedConditional"),
                reports.stream().map(item -> item.code().substring("preprocessing.".length())).toList());
            assertEquals(List.of(1, 2, 3, 6, 7, 8, 9, 11),
                reports.stream().map(item -> item.fragment().orElseThrow().begin().line()).toList());
            assertEquals(text.length(), inactive(graph).getLast().range().end().offset());
        }
    }

    @Test
    void skipsLeadingWhitespaceAndMalformedOrdinaryTokensInAnInactiveBody() {
        final String text = "#if 0\n   @@@\n  #error hidden\n#endif\nint tail() {}\n";
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(text);
            assertEquals(List.of("tail"), functions(graph));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            assertEquals(text.indexOf("   @"), inactive(graph).getFirst().range().begin().offset());
        }
    }

    @Test
    void selectsUndefinedFallbackAndKeepsStackLocal() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse("#ifdef UNKNOWN\nint first() {}\n#else\nint fallback() {}\n#endif\n");
            assertEquals(List.of("fallback"), functions(graph));
            assertEquals(1, inactive(graph).size());
            parser.parse("#if 0\n");
            assertEquals(List.of("tail"), functions(parser.parse("int tail() {}")));
        }
    }

    private static List<InactiveCode> inactive(final Graph graph) {
        return graph.edges(graph.root()).stream().filter(edge -> edge.relation() == Relation.HAS_INACTIVE_CODE)
            .map(Edge::node).map(InactiveCode.class::cast)
            .sorted(Comparator.comparingInt(item -> item.range().begin().offset())).toList();
    }

    private static List<String> functions(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().stream().map(Function::name).toList();
    }
}
