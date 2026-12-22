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

@Statement(corpus = "cpp/03", id = "16.1/1", title = "Controlling Conditional Inclusion")
class CppConditionGrammarStatementTest {
    @Test
    void selectsIntegralConstantExpressionsWithProfileCharacterValues() {
        final var source = """
            #if 'ab' == 0x6162 && L'ab' == 98 && '\\x41' == 65 && L'\\u0416' == 0x416
            int characters();
            #endif
            #if 'abcde' == 0x62636465 && '\\377ABC' == -12500413 && L'a\\U0001F600' == 128512
            int boundaries();
            #endif
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of("characters", "boundaries"),
                ((TranslationUnit) graph.root()).functions().stream().map(Function::name).toList());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void checksBothWrittenDefinedFormsAndNormalizesKeywordsOnlyAsOperands() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("keywords.cpp", """
                #define FLAG 9
                #define WORD sizeof
                #if defined FLAG and defined(FLAG) and !defined MISSING and !defined(MISSING)
                int definedForms();
                #endif
                #if !WORD && !new && !delete && (int) == 0 && true && !false
                int names();
                #endif
                #if static_cast < 1 > (0)
                int comparison();
                #endif
                """));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertEquals(List.of("definedForms", "names", "comparison"),
                    ((TranslationUnit) graph.root()).functions().stream().map(f -> f.name()).toList());
                final var conditions = CppDirectiveStatementTest.occurrences(graph).stream()
                    .filter(d -> d.name().equals("if")).toList();
                assertEquals(List.of(), DirectiveLifecycleChecks.expansionNames(graph, conditions.getFirst()));
                assertEquals(List.of("WORD"), DirectiveLifecycleChecks.expansionNames(graph, conditions.get(1)));
                final var terms = DirectiveLifecycleChecks.targets(graph, conditions.get(1),
                    com.kniazkov.cpg.graph.Relation.HAS_CONDITION_OPERAND).stream()
                    .map(com.kniazkov.cpg.tree.cpp.ConditionOperand.class::cast).toList();
                assertEquals(List.of("delete", "int", "new", "sizeof"), terms.stream()
                    .filter(t -> t.kind().equals("identifierZero")).map(t -> t.spelling()).sorted().toList());
            }
        }
    }

    @Test
    void onlyCheckedActualCastsAreRejectedAndTailStillParses() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("casts.cpp", """
                #define NAMED static_cast<int>(1)
                #if NAMED
                #error named cast selected
                #endif
                #if (unsigned long)1
                #error c cast selected
                #endif
                #if 1
                int kept();
                #elif const_cast<int>(1)
                #error skipped cast selected
                #endif
                int tail();
                """)));
            final var reports = DiagnosticCollector.findings(graph);
            assertEquals(List.of(2, 5), reports.stream()
                .map(f -> f.diagnostic().fragment().orElseThrow().begin().line()).toList());
            assertTrue(reports.stream().allMatch(f -> f.anchors().size() == 1
                && f.diagnostic().code().equals("preprocessing.invalidCondition")
                && f.diagnostic().phase() == com.kniazkov.cpg.tree.Diagnostic.Phase.PREPROCESSING));
            assertEquals(List.of("kept", "tail"), ((TranslationUnit) graph.root()).functions().stream()
                .map(f -> f.name()).toList());
        }
    }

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
