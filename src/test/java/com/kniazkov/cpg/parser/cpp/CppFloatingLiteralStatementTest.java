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
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.FloatingLiteral.Precision;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.3/1", title = "Floating Literals")
class CppFloatingLiteralStatementTest {
    @Test
    void targetRangePrecisionAndTypeIdentityCompleteTheCorpusContract() throws Exception {
        final var target = new CppFloatingProfileTest();
        target.exactIssueFixtureDistinguishesAllThreeKindsEvenWithSameNumericalFormat();
        target.exactRationalTiesAndSubnormalTransitionsChooseEvenCoefficientAcrossAllFormats();
        target.exactFiniteBoundsAndConservativeUnderflowRetainSyntaxNoFabricatedValueAndRecovery();
        target.distinctProfilesAreScopedToUnitsAndMacroMatchesDirectWhileUnknownDoesNotInventRange();
    }

    @Test
    void exactIssueFixtureRetainsFiveDifferentWrittenFormsAndRequestedPrecisionThroughJson() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/floating-literals.cpp"));
        assertEquals("int f() { log(.5,5.,1e2,1.5F,2.0L); return 0; }\n", text);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                final var original = parser.parse(new StringSource("floating-literals.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var statements = assertInstanceOf(TranslationUnit.class, graph.root())
                        .functions().getFirst().body().statements();
                    final var call = assertInstanceOf(NamedCall.class,
                        assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow());
                    final var vectors = List.of(
                        new Vector(".5", ".5", 0, Precision.DOUBLE, 5, -1),
                        new Vector("5.", "5.", 0, Precision.DOUBLE, 5, 0),
                        new Vector("1e2", "1", 2, Precision.DOUBLE, 1, 2),
                        new Vector("1.5F", "1.5", 0, Precision.FLOAT, 15, -1),
                        new Vector("2.0L", "2.0", 0, Precision.LONG_DOUBLE, 20, -1));
                    assertEquals(vectors.size(), call.arguments().size());
                    for (int i = 0; i < vectors.size(); i++) {
                        final var literal = assertInstanceOf(FloatingLiteral.class, call.arguments().get(i));
                        check(graph, literal, vectors.get(i));
                        assertEquals(vectors.get(i).spelling(), CppMacroArgumentCountStatementTest.text(text, literal));
                    }
                    assertEquals(5, call.arguments().stream().distinct().count());
                    final var tail = assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow();
                    assertEquals(0, graph.property(tail, Properties.CONSTANT_VALUE).orElseThrow());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void frozenDecimalGrammarAcceptsAllSuffixCasesAndBothOmittedPartsWithNoHostLocale() throws Exception {
        final var vectors = List.of(
            new Vector("1.5", "1.5", 0, Precision.DOUBLE, 15, -1),
            new Vector("1.5f", "1.5", 0, Precision.FLOAT, 15, -1),
            new Vector("1.5l", "1.5", 0, Precision.LONG_DOUBLE, 15, -1),
            new Vector("1e3", "1", 3, Precision.DOUBLE, 1, 3),
            new Vector(".5", ".5", 0, Precision.DOUBLE, 5, -1),
            new Vector("5.", "5.", 0, Precision.DOUBLE, 5, 0),
            new Vector("09.00E-02f", "09.00", -2, Precision.FLOAT, 900, -4),
            new Vector("1.e+02L", "1.", 2, Precision.LONG_DOUBLE, 1, 2),
            new Vector(".05E+2F", ".05", 2, Precision.FLOAT, 5, 0),
            new Vector("000.000", "000.000", 0, Precision.DOUBLE, 0, -3),
            new Vector("0e-5", "0", -5, Precision.DOUBLE, 0, -5),
            new Vector("1E2l", "1", 2, Precision.LONG_DOUBLE, 1, 2));
        final var text = new StringBuilder();
        for (int i = 0; i < vectors.size(); i++) {
            text.append("int f").append(i).append("() { return ").append(vectors.get(i).spelling()).append("; }\n");
        }
        // The test's separate child JVM locale is set by the packaged CLI integration.
        // This form API itself exposes ASCII digits and the literal point, not a locale formatter.
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text.toString());
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                for (int i = 0; i < vectors.size(); i++) {
                    final var v = vectors.get(i);
                    check(graph, expression(graph, "f" + i), v);
                    assertEquals(CppToken.Kind.FLOATING_LITERAL, CppLexer.lex(new StringSource(v.spelling())).tokens().getFirst().kind());
                    assertEquals(PreprocessingLexer.Kind.NUMBER,
                        PreprocessingLexer.lex(new StringSource(v.spelling())).getFirst().kind());
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void hugePositiveAndNegativeExponentsAndMantissasStaySymbolicAndExact() throws Exception {
        final String huge = "9".repeat(2048);
        final String mantissa = "1234567890".repeat(128) + ".0001";
        final String text = "int positive() { return " + mantissa + "e+" + huge + "L; }\n"
            + "int negative() { return .01e-" + huge + "; }\n"
            + "int zero() { return 0.e+" + huge + "F; }\nint tail() { return 4; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var positive = expression(graph, "positive");
                final var negative = expression(graph, "negative");
                final var zero = expression(graph, "zero");
                assertEquals(mantissa, positive.mantissa());
                assertEquals(new BigInteger(mantissa.replace(".", "")), positive.significand());
                assertEquals(new BigInteger(huge), positive.exponent());
                assertEquals(new BigInteger(huge).subtract(BigInteger.valueOf(4)), positive.decimalExponent());
                assertEquals(new BigInteger(huge).negate(), negative.exponent());
                assertEquals(new BigInteger(huge).negate().subtract(BigInteger.TWO), negative.decimalExponent());
                assertEquals(BigInteger.ONE, negative.significand());
                assertEquals(BigInteger.ZERO, zero.significand());
                assertEquals(new BigInteger(huge), zero.exponent());
                for (final var literal : List.of(positive, negative)) {
                    assertUnknownType(graph, literal);
                    assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_COEFFICIENT).isEmpty());
                }
                assertEquals(2, DiagnosticCollector.collect(graph).size());
                final var high = assertInstanceOf(Diagnostic.class,
                    CppFunctionMacroExpansionStatementTest.only(graph, positive, Relation.HAS_DIAGNOSTIC));
                final var low = assertInstanceOf(Diagnostic.class,
                    CppFunctionMacroExpansionStatementTest.only(graph, negative, Relation.HAS_DIAGNOSTIC));
                assertEquals("aboveMaximum", high.parameters().getLast());
                assertEquals("belowMinimum", low.parameters().getLast());
                assertEquals(BigInteger.ZERO, graph.property(zero, Properties.FLOATING_CONSTANT_COEFFICIENT).orElseThrow());
                assertEquals(0, graph.property(zero, Properties.FLOATING_CONSTANT_EXPONENT).orElseThrow());
                assertEquals("FLOAT", assertInstanceOf(com.kniazkov.cpg.tree.ComputedType.class,
                    CppFunctionMacroExpansionStatementTest.only(graph, zero, Relation.HAS_TYPE)).kind().name());
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    @Test
    void malformedCandidateReportsWholeSpellingAndRecoversAfterMacroOrPaste() throws Exception {
        final String text = "#define BAD 1e+\n#define JOIN(a,b) a ## b\n#define STR(x) #x\n"
            + "int exponent() { return 1e+; }\nint suffix() { return 1.0ff; }\nint extra() { return 1e2u; }\n"
            + "int dots() { return .5.6; }\nint macro() { return BAD; }\nint paste() { return JOIN(1e,+); }\n"
            + "const char* raw() { return STR(1e+); }\nint tail() { return 4; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("bad-float.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var names = List.of("exponent", "suffix", "extra", "dots", "macro", "paste");
                final var physical = List.of("1e+", "1.0ff", "1e2u", ".5.6", "BAD", "JOIN(1e,+)");
                final var spelling = List.of("1e+", "1.0ff", "1e2u", ".5.6", "1e+", "1e+");
                final var reason = List.of("floatingExponentDigits", "floatingSuffix", "floatingSuffix",
                    "floatingSuffix", "floatingExponentDigits", "floatingExponentDigits");
                assertEquals(names.size(), DiagnosticCollector.collect(graph).size());
                for (int i = 0; i < names.size(); i++) {
                    final var error = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, names.get(i)));
                    final var report = assertInstanceOf(Diagnostic.class, CppFunctionMacroExpansionStatementTest.only(graph, error, Relation.HAS_DIAGNOSTIC));
                    assertEquals("syntax.invalidFloatingLiteral", report.code());
                    assertEquals(List.of(spelling.get(i), reason.get(i)), report.parameters());
                    assertEquals(physical.get(i), CppMacroArgumentCountStatementTest.text(text, report));
                    assertEquals(error.fragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                }
                assertEquals("1e+", assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class,
                    DirectiveLifecycleChecks.expression(graph, "raw")).value());
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    @Test
    void laterEditionHexFloatAndMissingPointOrExponentNeverBecomeFloatingValues() throws Exception {
        final String text = "int hex() { return 0x1.0p2; } int suffix() { return 1f; } int tail() { return 4; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(text));
            assertEquals(2, DiagnosticCollector.collect(graph).size());
            for (final String name : List.of("hex", "suffix")) {
                final var error = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(graph, name));
                assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
            }
            assertEquals(List.of("syntax.unconvertedNumber", "invalidInteger"),
                DiagnosticCollector.collect(graph).stream().map(Diagnostic::code).toList());
            assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
        }
    }

    @Test
    void directAndMacroFloatingValuesPreserveWrittenTokenOriginAndUnaryMinusIsSeparate() throws Exception {
        final String text = "#define M 1.5e2\nint direct() { return 1.5e2; }\nint macro() { return M; }\n"
            + "int negative() { return -0.0F; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("floating-macro.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var direct = expression(graph, "direct");
                final var generated = expression(graph, "macro");
                final var vector = new Vector("1.5e2", "1.5", 2, Precision.DOUBLE, 15, 1);
                check(graph, direct, vector);
                check(graph, generated, vector);
                assertEquals("1.5e2", CppMacroArgumentCountStatementTest.text(text, direct));
                assertEquals("M", CppMacroArgumentCountStatementTest.text(text, generated));
                assertTrue(DirectiveLifecycleChecks.targets(graph, direct, Relation.HAS_MACRO_EXPANSION).isEmpty());
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, generated, Relation.HAS_MACRO_EXPANSION);
                final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                assertEquals("1.5e2", DirectiveLifecycleChecks.name(graph, token));
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("1.5e2", CppMacroArgumentCountStatementTest.text(text, origin));
                final var negative = assertInstanceOf(com.kniazkov.cpg.tree.Negation.class,
                    DirectiveLifecycleChecks.expression(graph, "negative"));
                final var zero = assertInstanceOf(FloatingLiteral.class, negative.operand());
                check(graph, zero, new Vector("0.0F", "0.0", 0, Precision.FLOAT, 0, -1));
                assertTrue(DirectiveLifecycleChecks.targets(graph, negative, Relation.HAS_TYPE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    static FloatingLiteral expression(final Graph graph, final String name) {
        return assertInstanceOf(FloatingLiteral.class, DirectiveLifecycleChecks.expression(graph, name));
    }

    static void assertUnknownType(final Graph graph, final FloatingLiteral literal) {
        assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_TYPE).isEmpty());
        assertTrue(graph.property(literal, Properties.VALUE).isEmpty());
        assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(literal, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
    }

    static void check(final Graph graph, final FloatingLiteral literal, final Vector vector) {
        assertEquals(vector.spelling(), literal.spelling());
        assertEquals(vector.mantissa(), literal.mantissa());
        assertEquals(BigInteger.valueOf(vector.exponent()), literal.exponent());
        assertEquals(vector.precision(), literal.precision());
        assertEquals(BigInteger.valueOf(vector.significand()), literal.significand());
        assertEquals(BigInteger.valueOf(vector.decimalExponent()), literal.decimalExponent());
        final var kind = assertInstanceOf(com.kniazkov.cpg.tree.ComputedType.class,
            CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_TYPE)).kind();
        assertEquals(vector.precision().name(), kind.name());
        assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_COEFFICIENT).isPresent());
        assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_EXPONENT).isPresent());
        assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
    }

    record Vector(String spelling, String mantissa, int exponent, Precision precision, int significand, int decimalExponent) { }
}
