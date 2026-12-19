/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.1/1", title = "Controlling Conditional Inclusion", missing = {
    "Check the complete integer evaluator and target-specific constant semantics."
})
class CppConditionGrammarStatementTest {
    @Test
    void handsTypedPrecedenceAndRightAssociativeChoiceToTheEvaluator() {
        final var calls = new java.util.ArrayList<ConditionSyntax.Expression>();
        final var reader = new CppPreprocessor.ConditionEvaluator() {
            @Override public Optional<Boolean> evaluate(final List<String> tokens) {
                throw new AssertionError("Expected syntax handoff");
            }
            @Override public Optional<Boolean> evaluateParsed(final ConditionSyntax.Expression expression,
                                                                final List<String> tokens) {
                calls.add(expression);
                return Optional.of(true);
            }
        };
        CppPreprocessor.scan(new StringSource("""
            #define LEVEL 1
            #if defined(LEVEL) && (1 + 2 * 3 >= 7 ? 1 : 0 ? 2 : 3)
            #endif
            #if 8 - 3 - 2
            #endif
            """), reader);
        final var root = assertInstanceOf(ConditionSyntax.Binary.class, calls.getFirst());
        assertEquals("&&", root.operator());
        assertEquals(new ConditionSyntax.Atom("1"), root.left());
        final var choice = assertInstanceOf(ConditionSyntax.Choice.class,
            assertInstanceOf(ConditionSyntax.Group.class, root.right()).expression());
        final var comparison = assertInstanceOf(ConditionSyntax.Binary.class, choice.test());
        assertEquals(">=", comparison.operator());
        final var addition = assertInstanceOf(ConditionSyntax.Binary.class, comparison.left());
        assertEquals("+", addition.operator());
        assertEquals("*", assertInstanceOf(ConditionSyntax.Binary.class, addition.right()).operator());
        assertInstanceOf(ConditionSyntax.Choice.class, choice.no());
        final var subtraction = assertInstanceOf(ConditionSyntax.Binary.class, calls.getLast());
        assertEquals("-", assertInstanceOf(ConditionSyntax.Binary.class, subtraction.left()).operator());
    }

    @Test
    void recognizesEachSupportedOperatorWithoutEvaluatingOperands() {
        for (final String operator : List.of("||", "&&", "|", "^", "&", "==", "!=", "<", "<=", ">", ">=",
            "<<", ">>", "+", "-", "*", "/", "%", "and", "or", "xor", "bitand", "bitor", "not_eq")) {
            assertInstanceOf(ConditionSyntax.Binary.class, ConditionSyntax.parse(List.of("1", operator, "0")));
        }
        for (final String operator : List.of("+", "-", "!", "~", "not", "compl")) {
            assertInstanceOf(ConditionSyntax.Unary.class, ConditionSyntax.parse(List.of(operator, "1")));
        }
        assertThrows(ConditionSyntax.InvalidCondition.class, () -> ConditionSyntax.parse(List.of("1", "2")));
    }

    @Test
    void flagsInvalidDeadOperandCastAndTailOnceWhileKeepingZeroAndSkippedBranchUnmarked() throws Exception {
        final String source = """
            #if 0 && (1 + )
            #error dead
            #endif
            #if (int)+1
            #error cast
            #endif
            #if 1 2
            #error tail
            #endif
            #if 0
            #error validFalse
            #endif
            #if 1
            int kept() { return 1; }
            #elif 0 ? : 1
            #error skipped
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
                assertEquals(List.of(1, 4, 7), diagnostics.stream()
                    .map(diagnostic -> diagnostic.fragment().orElseThrow().begin().line()).toList());
                assertTrue(diagnostics.stream().allMatch(diagnostic -> diagnostic.code().equals("preprocessing.invalidCondition")));
                assertEquals(3, graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                    .filter(node -> graph.property(node, DirectiveOccurrence.INVALID_CONDITION).orElse(false)).count());
                final var zero = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
                    .filter(node -> CppMacroArgumentCountStatementTest.text(source, node).equals("#if 0"))
                    .findFirst().orElseThrow();
                assertTrue(graph.property(zero, DirectiveOccurrence.INVALID_CONDITION).isEmpty());
            }
        }
    }
}
