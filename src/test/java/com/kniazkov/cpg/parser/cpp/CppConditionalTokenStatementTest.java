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
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.1/2", title = "Tokens After Macro Replacement", missing = {
    "Check the complete preprocessing-token and expression profile when the remaining operand grammar is enabled."
})
class CppConditionalTokenStatementTest {
    @Test
    void bothDefinedFormsProtectOperandAndAllowedMacrosNormalizeAtTheEvaluatorBoundary() {
        final String source = """
            #define FLAG 1
            #define ONE() 1
            #define ALIAS ONE
            #if defined(FLAG)
            int parenthesized() { return 1; }
            #endif
            #if defined FLAG
            int bare() { return 1; }
            #endif
            #if ALIAS()
            int alias() { return 1; }
            #endif
            #if unknown
            #error unreachable
            #endif
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            assertEquals(List.of("parenthesized", "bare", "alias"),
                ((TranslationUnit) graph.root()).functions().stream().map(Function::name).toList());
        }
        final var terms = new java.util.ArrayList<List<String>>();
        CppPreprocessor.scan(new StringSource("#define NUM 42\n#if NUM\n#endif\n"), tokens -> {
            terms.add(tokens);
            return Optional.of(false);
        });
        assertEquals(List.of(List.of("42")), terms);
    }

    @Test
    void badTokensAndGeneratedDefinedMarkOnlyEligibleConditionsAfterJson() throws Exception {
        final String source = """
            #define QUERY defined
            #if defined(3)
            #error malformed
            #endif
            #if QUERY FLAG
            #error generated
            #endif
            #define BAD 0xZZ
            #if BAD
            #error bad
            #endif
            #if 1
            int kept() { return 1; }
            #elif defined(3)
            #error skipped
            #endif
            #if 0
            #elif defined(3)
            #error eligible
            #endif
            int tail() { return 9; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                assertEquals(List.of("kept", "tail"), ((TranslationUnit) graph.root()).functions().stream()
                    .map(Function::name).toList());
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(List.of(2, 5, 9, 18), diagnostics.stream()
                    .map(item -> item.fragment().orElseThrow().begin().line()).toList());
                assertTrue(diagnostics.stream().allMatch(item -> item.code().equals("preprocessing.invalidCondition")));
                final var marked = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                    .filter(node -> graph.property(node, DirectiveOccurrence.INVALID_CONDITION).orElse(false)).toList();
                assertEquals(4, marked.size());
                assertTrue(marked.stream().allMatch(node -> graph.edges(node).stream()
                    .filter(edge -> edge.relation() == Relation.HAS_DIAGNOSTIC).count() == 1));
                final var zero = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                    .filter(node -> CppMacroArgumentCountStatementTest.text(source, node).equals("#if 0"))
                    .findFirst().orElseThrow();
                assertTrue(graph.property(zero, DirectiveOccurrence.INVALID_CONDITION).isEmpty());
            }
        }
    }
}
