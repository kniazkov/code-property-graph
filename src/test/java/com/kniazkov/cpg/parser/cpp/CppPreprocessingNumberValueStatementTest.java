/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.InactiveCode;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.9/2", title = "Preprocessing Numbers Have No Type or Value")
class CppPreprocessingNumberValueStatementTest {

    @Test
    void phaseThreeNumbersAreOnlySpellingAndPhaseSevenProducesTypedValues() throws Exception {
        final var source = new StringSource("number-tokens.cpp", "42 3.14");
        final var before = PreprocessingLexer.lex(source);
        assertEquals(List.of(PreprocessingLexer.Kind.NUMBER, PreprocessingLexer.Kind.NUMBER),
            before.subList(0, 2).stream().map(PreprocessingLexer.Token::kind).toList());
        assertEquals(List.of("42", "3.14"), before.subList(0, 2).stream().map(PreprocessingLexer.Token::spelling).toList());
        assertEquals(List.of("42", "3.14"), before.subList(0, 2).stream().map(t -> source.text(t.fragment())).toList());
        final var after = CppLexer.lex(source).tokens();
        assertEquals(List.of(CppToken.Kind.DECIMAL_INTEGER, CppToken.Kind.FLOATING_LITERAL),
            after.subList(0, 2).stream().map(CppToken::kind).toList());
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse("int i() { return 42; } double d() { return 3.14; }");
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var integer = DirectiveLifecycleChecks.value(graph, "i");
                assertEquals(42, integer.value());
                assertEquals(42, graph.property(integer, Properties.CONSTANT_VALUE).orElseThrow());
                assertEquals(ComputedType.Kind.INT, CppLiteralKindsStatementTest.kind(graph, integer));
                checkFloating(graph, CppFloatingLiteralStatementTest.expression(graph, "d"));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void sameNumberInsideStringizationAndInactiveCodeNeverAcquiresNumericTypeOrValue() throws Exception {
        final String text = """
            #define V 3.14
            #define STR(x) #x
            #if 0
            double inactive() { return 3.14; }
            #endif
            double direct() { return 3.14; }
            double macro() { return V; }
            const char* raw() { return STR(3.14); }
            int zero() { return 0; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("number-contexts.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var list = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
                assertEquals(List.of("direct", "macro", "raw", "zero"), list.stream().map(f -> f.name()).toList());
                final var direct = CppFloatingLiteralStatementTest.expression(graph, "direct");
                final var macro = CppFloatingLiteralStatementTest.expression(graph, "macro");
                checkFloating(graph, direct);
                checkFloating(graph, macro);
                assertSame(CppFunctionMacroExpansionStatementTest.only(graph, direct, Relation.HAS_TYPE),
                    CppFunctionMacroExpansionStatementTest.only(graph, macro, Relation.HAS_TYPE));
                assertEquals("3.14", CppMacroArgumentCountStatementTest.text(text, direct));
                assertEquals("V", CppMacroArgumentCountStatementTest.text(text, macro));
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, macro, Relation.HAS_MACRO_EXPANSION);
                final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                assertEquals("3.14", DirectiveLifecycleChecks.name(graph, token));
                noNumericValue(graph, token);
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("3.14", CppMacroArgumentCountStatementTest.text(text, origin));
                noNumericValue(graph, origin);
                final var raw = assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "raw"));
                assertEquals("3.14", raw.value());
                assertEquals("STR(3.14)", CppMacroArgumentCountStatementTest.text(text, raw));
                CppStringArrayTest.array(graph, raw, ComputedType.Kind.CHAR, 5);
                assertEquals(List.of(51, 46, 49, 52, 0).stream().map(BigInteger::valueOf).toList(),
                    raw.executionCodes().orElseThrow());
                noNumericValue(graph, raw);
                final var argument = CppFunctionMacroExpansionStatementTest.only(graph, raw, Relation.MACRO_ARGUMENT_ORIGIN);
                assertEquals("3.14", CppMacroArgumentCountStatementTest.text(text, argument));
                noNumericValue(graph, argument);
                final var inactive = assertInstanceOf(InactiveCode.class, CppFunctionMacroExpansionStatementTest.only(
                    graph, graph.root(), Relation.HAS_INACTIVE_CODE));
                assertEquals("double inactive() { return 3.14; }\n", CppMacroArgumentCountStatementTest.text(text, inactive));
                noNumericValue(graph, inactive);
                assertEquals(2, graph.treeNodes().stream().filter(FloatingLiteral.class::isInstance).count());
                final var zero = DirectiveLifecycleChecks.value(graph, "zero");
                assertEquals(0, graph.property(zero, Properties.CONSTANT_VALUE).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void failedPhaseSevenConversionCannotCreateTypeOrValueButRetainsEntireTokenAndRecovers() throws Exception {
        final String text = "#define BAD 1e+\ndouble direct() { return 1e+; }\ndouble macro() { return BAD; }\nint tail() { return 0; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("number-errors.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertEquals(2, DiagnosticCollector.collect(graph).size());
                for (final String name : List.of("direct", "macro")) {
                    final var error = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, name));
                    final var diagnostic = assertInstanceOf(Diagnostic.class,
                        CppFunctionMacroExpansionStatementTest.only(graph, error, Relation.HAS_DIAGNOSTIC));
                    assertEquals("syntax.invalidFloatingLiteral", diagnostic.code());
                    assertEquals(List.of("1e+", "floatingExponentDigits"), diagnostic.parameters());
                    assertEquals(name.equals("direct") ? "1e+" : "BAD", CppMacroArgumentCountStatementTest.text(text, diagnostic));
                    assertEquals(error.fragment().orElseThrow().begin(), diagnostic.fragment().orElseThrow().begin());
                    assertEquals(error.fragment().orElseThrow().end(), diagnostic.fragment().orElseThrow().end());
                    noNumericValue(graph, error);
                }
                assertEquals(0, graph.property(DirectiveLifecycleChecks.value(graph, "tail"), Properties.CONSTANT_VALUE).orElseThrow());
            }
        }
    }

    static void checkFloating(final Graph graph, final FloatingLiteral value) {
        assertEquals("3.14", value.spelling());
        assertEquals(BigInteger.valueOf(314), value.significand());
        assertEquals(BigInteger.valueOf(-2), value.decimalExponent());
        assertEquals(FloatingLiteral.Precision.DOUBLE, value.precision());
        assertEquals(ComputedType.Kind.DOUBLE, CppLiteralKindsStatementTest.kind(graph, value));
        // 3.14 == 157/50 before rounding; binary64 rounds to 7070651414971679 * 2^-51.
        assertEquals(new BigInteger("7070651414971679"), graph.property(value, Properties.FLOATING_CONSTANT_COEFFICIENT).orElseThrow());
        assertEquals(-51, graph.property(value, Properties.FLOATING_CONSTANT_EXPONENT).orElseThrow());
        assertTrue(graph.property(value, Properties.CONSTANT_VALUE).isEmpty());
    }

    private static void noNumericValue(final Graph graph, final Node node) {
        // Stringized output can acquire an array type, never a numeric type or value.
        if (!(node instanceof StringLiteral)) {
            assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_TYPE).isEmpty());
        }
        assertTrue(graph.property(node, Properties.VALUE).isEmpty());
        assertTrue(graph.property(node, Properties.EXACT_INTEGER_VALUE).isEmpty());
        assertTrue(graph.property(node, Properties.CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(node, Properties.FLOATING_MANTISSA).isEmpty());
        assertTrue(graph.property(node, Properties.FLOATING_CONSTANT_COEFFICIENT).isEmpty());
        assertTrue(graph.property(node, Properties.FLOATING_CONSTANT_EXPONENT).isEmpty());
    }
}
