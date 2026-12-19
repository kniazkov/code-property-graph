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
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.StringLiteral;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.2/2", title = "How # Stringizes", missing = {
    "Check the original edge cases for universal-character-name spellings and invalid resulting literals."
})
class CppStringizingStatementTest {
    @Test
    void normalizesWhitespaceWithoutExpandingOrChangingLiteralSpellings() throws Exception {
        final String source = "#define N 16\n#define STR(x) #x\n"
            + "int f() { log(STR( N )); log(STR( a /* gap */ b )); log(STR(\"a\\\"b\\\\c\")); return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var strings = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).sorted(java.util.Comparator.comparingInt(
                        n -> n.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(List.of("N", "a b", "\"a\\\"b\\\\c\""), strings.stream().map(StringLiteral::value).toList());
                final var item = strings.get(1);
                final var raw = CppFunctionMacroExpansionStatementTest.only(graph, item, Relation.MACRO_ARGUMENT_ORIGIN);
                assertEquals("a /* gap */ b", CppMacroArgumentCountStatementTest.text(source, raw));
                assertEquals("STR( a /* gap */ b )", CppMacroArgumentCountStatementTest.text(source, item));
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, item, Relation.HAS_MACRO_EXPANSION);
                final var definition = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_DEFINITION);
                assertEquals("#define STR(x) #x", CppMacroArgumentCountStatementTest.text(source, definition));
            }
        }
    }
    @Test
    void generatedInvocationsUseExpandedTokensAndKeepSeparateLineageAfterJson() throws Exception {
        final String source = """
            #define N 16
            #define STR(x) #x
            #define XSTR(x) STR(x)
            #define TAG(x) STR(id x)
            int f() { log(STR(N)); log(XSTR(N)); log(TAG(N)); log(XSTR(8)); return 0; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var roundTrip = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            for (final var graph : List.of(original, roundTrip)) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var strings = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).sorted(java.util.Comparator.comparingInt(
                        item -> item.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(List.of("N", "16", "id 16", "8"), strings.stream().map(StringLiteral::value).toList());
                final var root = CppFunctionMacroExpansionStatementTest.only(graph, strings.get(1), Relation.HAS_MACRO_EXPANSION);
                final var inner = graph.edges(root).stream().filter(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)
                    .map(e -> e.node()).filter(n -> graph.property(n, com.kniazkov.cpg.tree.Properties.NAME)
                        .orElseThrow().equals("STR")).findFirst().orElseThrow();
                final var invocation = CppFunctionMacroExpansionStatementTest.only(graph, inner, Relation.HAS_MACRO_INVOCATION);
                final var argument = CppFunctionMacroExpansionStatementTest.only(graph, invocation, Relation.HAS_MACRO_ARGUMENT);
                final var token = CppFunctionMacroExpansionStatementTest.only(graph, argument, Relation.HAS_MACRO_TOKEN);
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("16", CppMacroArgumentCountStatementTest.text(source, origin));
                final var raw = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_ARGUMENT_ORIGIN);
                assertEquals("N", CppMacroArgumentCountStatementTest.text(source, raw));
            }
        }
    }
}
