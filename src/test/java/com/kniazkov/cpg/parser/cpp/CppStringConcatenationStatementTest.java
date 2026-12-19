/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.4/3", title = "String Literal Concatenation")
class CppStringConcatenationStatementTest {
    @Test
    void joinsNarrowAndWideRunsWithoutExtendingAnEscapeAcrossTokens() throws Exception {
        final String source = "int f() { log(\"a\" \"b\"); log(L\"a\" L\"b\"); log(\"\\xA\" \"B\"); return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original,
                GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var strings = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).sorted(Comparator.comparingInt(
                        node -> node.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(List.of("ab", "ab", "\nB"), strings.stream().map(StringLiteral::value).toList());
                assertEquals(List.of(false, true, false), strings.stream().map(StringLiteral::wide).toList());
                assertEquals(List.of(10, 66), strings.getLast().value().codePoints().boxed().toList());
                assertEquals(List.of("\"\\xA\"", "\"B\""), strings.getLast().parts().stream()
                    .map(part -> CppMacroArgumentCountStatementTest.text(source, part)).toList());
            }
        }
    }

    @Test
    void mixedWidthsRecoverStaticallyWithoutAnAggregateValue() throws Exception {
        final String source = "int f() { log(\"a\" L\"b\"); return 9; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original,
                GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                assertEquals(List.of("syntax.mixedStringLiteralKinds"),
                    DiagnosticCollector.collect(graph).stream().map(report -> report.code()).toList());
                final var error = graph.treeNodes().stream().filter(ErrorExpression.class::isInstance)
                    .map(ErrorExpression.class::cast).findFirst().orElseThrow();
                assertEquals(List.of("\"a\"", "L\"b\""), error.children("recoveredArgument").stream()
                    .map(part -> CppMacroArgumentCountStatementTest.text(source, part)).toList());
                assertTrue(error.properties().get(StringLiteral.STRING_VALUE) == null);
                assertTrue(graph.treeNodes().stream().anyMatch(
                    node -> node instanceof com.kniazkov.cpg.tree.IntegerLiteral integer && integer.value() == 9));
            }
        }
    }

    @Test
    void macroPartKeepsExactTokenOriginEvenForEqualPhysicalRanges() throws Exception {
        final String source = """
            #define STR(x) #x
            #define PAIR "a" "a"
            int f() { log("tile_" STR(16)); log(PAIR); return 0; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original,
                GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var strings = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).sorted(Comparator.comparingInt(
                        node -> node.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(List.of("tile_16", "aa"), strings.stream().map(StringLiteral::value).toList());
                final var tile = strings.getFirst();
                final var firstPart = tile.parts().getFirst();
                final var macroPart = tile.parts().getLast();
                assertEquals("\"tile_\"", CppMacroArgumentCountStatementTest.text(source, firstPart));
                assertEquals("STR(16)", CppMacroArgumentCountStatementTest.text(source, macroPart));
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, macroPart, Relation.HAS_MACRO_EXPANSION);
                assertEquals("STR", graph.property(expansion, Properties.NAME).orElseThrow());
                assertTrue(graph.edges(tile).stream().anyMatch(edge -> edge.relation() == Relation.HAS_MACRO_EXPANSION
                    && edge.node() == expansion));
                final var parts = strings.getLast().parts();
                assertEquals(parts.getFirst().fragment().map(Fragment::begin), parts.getLast().fragment().map(Fragment::begin));
                final var t1 = CppFunctionMacroExpansionStatementTest.only(graph, parts.getFirst(), Relation.STRING_PART_ORIGIN);
                final var t2 = CppFunctionMacroExpansionStatementTest.only(graph, parts.getLast(), Relation.STRING_PART_ORIGIN);
                assertNotSame(t1, t2);
                assertNotSame(CppFunctionMacroExpansionStatementTest.only(graph, t1, Relation.MACRO_TOKEN_ORIGIN),
                    CppFunctionMacroExpansionStatementTest.only(graph, t2, Relation.MACRO_TOKEN_ORIGIN));
            }
        }
    }
}
