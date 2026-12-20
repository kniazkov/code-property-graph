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
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.InactiveCode;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.1/3", title = "Nonzero Conditions for #if and #elif")
class CppConditionBranchStatementTest {
    @Test
    void choosesTheCanonicalBranchesAndReportsOnlyTheEvaluatedFaultAfterJson() throws Exception {
        final String source = """
            #define LEVEL 8
            #if 0 && (1 / 0)
            #error skipped
            #elif defined(LEVEL) && LEVEL == 8 && !UNKNOWN
            int fast();
            #endif
            #if 1 / 0
            #error hidden
            #elif -2
            int fallback();
            #endif
            int after();
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var snapshot : List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)))) {
                assertEquals(List.of("fast", "fallback", "after"), ((TranslationUnit) snapshot.root()).functions().stream()
                    .map(Function::name).toList());
                final var error = DiagnosticCollector.collect(snapshot).getFirst();
                assertEquals(List.of("preprocessing.divisionByZero"),
                    DiagnosticCollector.collect(snapshot).stream().map(d -> d.code()).toList());
                assertEquals(7, error.fragment().orElseThrow().begin().line());
                final var bad = snapshot.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                    .filter(node -> snapshot.property(node, DirectiveOccurrence.INVALID_CONDITION).orElse(false))
                    .findFirst().orElseThrow();
                assertEquals(7, bad.fragment().orElseThrow().begin().line());
                assertEquals(error, CppFunctionMacroExpansionStatementTest.only(snapshot, bad, Relation.HAS_DIAGNOSTIC));
                final var inactive = snapshot.nodes().stream().filter(InactiveCode.class::isInstance).toList();
                assertTrue(List.of("#error skipped", "#error hidden").stream().allMatch(text -> inactive.stream()
                    .anyMatch(node -> CppMacroArgumentCountStatementTest.text(source, node).contains(text))));
            }
        }
    }

    @Test
    void expressionMacrosLinkToTheirDefinitionAndLaterScansAreIsolated() throws Exception {
        final String source = """
            #define LOAD(x) ((x) + 1)
            #if LOAD(1) == 2 && defined LOAD
            int first();
            #endif
            #if LOAD(-1)
            #error Unexpected
            #else
            int second();
            #endif
            #undef LOAD
            #if defined(LOAD)
            #error Unexpected
            #endif
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var graph = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            assertEquals(List.of("first", "second"), ((TranslationUnit) graph.root()).functions().stream().map(Function::name).toList());
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            final var condition = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                .filter(node -> CppMacroArgumentCountStatementTest.text(source, node).startsWith("#if LOAD(1)"))
                .findFirst().orElseThrow();
            final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, condition, Relation.HAS_MACRO_EXPANSION);
            final var definition = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_DEFINITION);
            assertEquals("#define LOAD(x) ((x) + 1)", CppMacroArgumentCountStatementTest.text(source, definition));
            final var fresh = parser.parse("#if defined(LOAD)\n#error prior\n#endif\nint fresh();");
            assertEquals(List.of(), DiagnosticCollector.collect(fresh));
        }
    }
}
