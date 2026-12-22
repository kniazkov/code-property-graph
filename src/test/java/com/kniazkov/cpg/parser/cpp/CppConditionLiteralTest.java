/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.ConditionOperand;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CppConditionLiteralTest {
    @Test
    void acceptsRadicesSuffixesAndProjectBitBoundaries() {
        assertValue("0", "0", false);
        assertValue("42", "42", false);
        assertValue("052", "42", false);
        assertValue("0x2a", "42", false);
        assertValue("42u", "42", true);
        assertValue("42L", "42", false);
        assertValue("42lU", "42", true);
        assertValue("0x100000000", "4294967296", false);
        assertValue("9223372036854775807", "9223372036854775807", false);
        assertValue("0x8000000000000000", "9223372036854775808", true);
        assertValue("9223372036854775808L", "9223372036854775808", true);
        assertValue("0xffffffffffffffffUL", "18446744073709551615", true);
        for (final var invalid : List.of("08", "1LL", "1UU", "9223372036854775808", "18446744073709551616U")) {
            assertThrows(IllegalArgumentException.class, () -> decode(invalid));
        }
    }

    @Test
    void sharesCharacterEscapeDecodingAndRecognizesBooleans() {
        assertValue("'A'", "65", false);
        assertValue("L'A'", "65", false);
        assertValue("'\\n'", "10", false);
        assertValue("'\\101'", "65", false);
        assertValue("'\\x41'", "65", false);
        assertValue("true", "1", false);
        assertValue("false", "0", false);
    }

    @Test
    void preservesSingleUnitsAndPacksOnlyRepresentableProfileCharacters() {
        assertValue("'\\377'", "255", false);
        assertValue("'\\u00E9'", "233", false);
        assertValue("L'\\U0001F600'", "128512", false);
        assertValue("'ab'", "24930", false);
        assertValue("'abcde'", "1650680933", false);
        assertValue("'x\\377ABC'", "-12500413", false);
        assertValue("L'a\\U0001F600'", "128512", false);
        for (final var invalid : List.of("''", "'\\u0416abcd'", "L'\\uD800a'", "'\\qbc'")) {
            assertThrows(IllegalArgumentException.class, () -> decode(invalid), invalid);
        }
    }

    @Test
    void handsDecodedValuesToEvaluatorWithoutApplyingOperators() {
        final var passed = new java.util.ArrayList<List<String>>();
        CppPreprocessor.scan(new StringSource("#if 0x100000000 + 'A'\n#endif\n"), new CppPreprocessor.ConditionEvaluator() {
            @Override public Optional<Boolean> evaluate(final List<String> tokens) {
                throw new AssertionError("Expected decoded operands");
            }

            @Override public Optional<Boolean> evaluateOperands(final ConditionSyntax.Expression expression,
                                                                final List<String> tokens, final List<ConditionOperand> operands) {
                passed.add(operands.stream().map(operand -> operand.value().toString()).toList());
                return Optional.of(false);
            }
        });
        assertEquals(List.of(List.of("4294967296", "65")), passed);
    }

    @Test
    void publicParserAndJsonKeepOperandValueSignAndLocalizedFailure() throws Exception {
        final String source = """
            #if 0xffffffffffffffffUL
            int large();
            #endif
            #if 'A'
            int letter();
            #endif
            #if 08
            #error bad
            #endif
            #if 1UX
            #endif
            #if 18446744073709551616U
            #endif
            #if true
            int truth();
            #endif
            #if false
            #error unreachable
            #endif
            int tail();
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original,
                GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                final var operands = graph.nodes().stream().filter(ConditionOperand.class::isInstance)
                    .map(ConditionOperand.class::cast).sorted(Comparator.comparingInt(
                        n -> n.range().begin().offset())).toList();
                assertEquals(List.of("18446744073709551615", "65", "1", "0"),
                    operands.stream().map(n -> n.value().toString()).toList());
                assertEquals(List.of(true, false, false, false), operands.stream().map(ConditionOperand::unsigned).toList());
                assertEquals(List.of("integer", "character", "boolean", "boolean"),
                    operands.stream().map(ConditionOperand::kind).toList());
                assertTrue(operands.stream().allMatch(node -> graph.nodes().stream()
                    .filter(DirectiveOccurrence.class::isInstance).anyMatch(directive -> graph.edges(directive).stream()
                        .anyMatch(edge -> edge.relation() == Relation.HAS_CONDITION_OPERAND && edge.node() == node))));
                assertEquals(List.of("08", "1UX", "18446744073709551616U"), DiagnosticCollector.collect(graph).stream()
                    .filter(diagnostic -> diagnostic.code().equals("preprocessing.invalidCondition"))
                    .map(diagnostic -> CppMacroArgumentCountStatementTest.text(source, diagnostic)).toList());
                assertEquals("tail", ((TranslationUnit) graph.root()).functions().getLast().name());
            }
        }
    }

    private static ConditionOperand decode(final String text) {
        final var source = new StringSource(text);
        return ConditionLiteralDecoder.decode(source.fragment(0, text.length()), text, text, 0);
    }

    private static void assertValue(final String token, final String value, final boolean unsigned) {
        final var decoded = decode(token);
        assertEquals(value, decoded.value().toString());
        assertEquals(unsigned, decoded.unsigned());
    }
}
