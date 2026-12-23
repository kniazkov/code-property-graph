/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppFloatingProfileTest {
    @Test
    void exactIssueFixtureDistinguishesAllThreeKindsEvenWithSameNumericalFormat() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/floating-types.cpp"));
        assertEquals("int f() { log(1.0f,1.0,1.0L); return 0; }\n", text);
        final var equal64 = CppTargetDataModel.DEFAULT.withFloatingProfile(new CppFloatingProfile(
            CppFloatingFormat.BINARY64, CppFloatingFormat.BINARY64, CppFloatingFormat.BINARY64));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.DEFAULT, equal64)) {
                final var original = parser.parse(new StringSource("floating-types.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                    assertEquals(model, CppTargetModels.forUnit(graph, unit));
                    final var statements = unit.functions().getFirst().body().statements();
                    final var call = assertInstanceOf(NamedCall.class,
                        assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow());
                    final var types = new java.util.ArrayList<ComputedType>();
                    final var raw = List.of("1.0f", "1.0", "1.0L");
                    for (int i = 0; i < raw.size(); i++) {
                        final var literal = assertInstanceOf(FloatingLiteral.class, call.arguments().get(i));
                        assertEquals(raw.get(i), literal.spelling());
                        assertEquals(raw.get(i), CppMacroArgumentCountStatementTest.text(text, literal));
                        assertEquals("1.0", literal.mantissa());
                        final var format = model.floatingProfile().format(literal.precision());
                        types.add(check(graph, literal, BigInteger.ONE.shiftLeft(format.precision() - 1), 1 - format.precision()));
                    }
                    assertEquals(3, types.stream().distinct().count());
                    assertEquals(List.of(ComputedType.Kind.FLOAT, ComputedType.Kind.DOUBLE, ComputedType.Kind.LONG_DOUBLE),
                        types.stream().map(ComputedType::kind).toList());
                    assertEquals(0, graph.property(assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow(),
                        Properties.CONSTANT_VALUE).orElseThrow());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void exactRationalTiesAndSubnormalTransitionsChooseEvenCoefficientAcrossAllFormats() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final var format : knownFormats()) {
                final var model = model(format);
                final int p = format.precision();
                final BigInteger one = BigInteger.ONE.shiftLeft(p - 1);
                final BigInteger twice = one.shiftLeft(1);
                final int scale = format.minimumScale();
                final var vectors = List.of(
                    new Vector("one", dyadic(BigInteger.ONE, 0), one, 1 - p),
                    new Vector("tieDown", dyadic(twice.add(BigInteger.ONE), -p), one, 1 - p),
                    new Vector("tieUp", dyadic(twice.add(BigInteger.valueOf(3)), -p), one.add(BigInteger.TWO), 1 - p),
                    new Vector("belowTie", dyadic(twice.shiftLeft(1).add(BigInteger.ONE), -p - 1), one, 1 - p),
                    new Vector("aboveTie", dyadic(twice.shiftLeft(1).add(BigInteger.valueOf(3)), -p - 1), one.add(BigInteger.ONE), 1 - p),
                    new Vector("carry", dyadic(twice.shiftLeft(1).subtract(BigInteger.ONE), -p), one, 2 - p),
                    new Vector("minSub", dyadic(BigInteger.ONE, scale), BigInteger.ONE, scale),
                    new Vector("lastSub", dyadic(one.subtract(BigInteger.ONE), scale), one.subtract(BigInteger.ONE), scale),
                    new Vector("firstNormal", dyadic(one, scale), one, scale),
                    new Vector("transition", dyadic(twice.subtract(BigInteger.ONE), scale - 1), one, scale));
                final var text = new StringBuilder();
                for (final var v : vectors) {
                    text.append("int ").append(v.name()).append("() { return ").append(v.spelling()).append("L; }\n");
                }
                final var original = parser.parse(new StringSource("rounding.cpp", text.toString()),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty(), format.name());
                    for (final var vector : vectors) {
                        final var literal = CppFloatingLiteralStatementTest.expression(graph, vector.name());
                        check(graph, literal, vector.coefficient(), vector.exponent());
                    }
                }
            }
        }
    }

    @Test
    void exactFiniteBoundsAndConservativeUnderflowRetainSyntaxNoFabricatedValueAndRecovery() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final var format : knownFormats()) {
                final var model = model(format);
                final BigInteger maxCoefficient = BigInteger.ONE.shiftLeft(format.precision()).subtract(BigInteger.ONE);
                final int maxScale = format.maximumScale();
                final int minScale = format.minimumScale();
                final String max = dyadic(maxCoefficient, maxScale);
                final String above = dyadic(maxCoefficient.shiftLeft(maxScale).add(BigInteger.ONE), 0);
                final String minimum = dyadic(BigInteger.ONE, minScale);
                final String below = dyadic(BigInteger.ONE, minScale - 1);
                final String text = "#define ABOVE " + above + "L\nint max() { return " + max + "L; }\n"
                    + "int tooBig() { return ABOVE; }\nint minimum() { return " + minimum + "L; }\n"
                    + "int tooSmall() { return " + below + "L; }\nint tail() { return 4; }\n";
                final var original = parser.parse(new StringSource("range.cpp", text), TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    check(graph, CppFloatingLiteralStatementTest.expression(graph, "max"), maxCoefficient, maxScale);
                    check(graph, CppFloatingLiteralStatementTest.expression(graph, "minimum"), BigInteger.ONE, minScale);
                    assertError(graph, text, "tooBig", "ABOVE", above + "L", format, "aboveMaximum");
                    assertError(graph, text, "tooSmall", below + "L", below + "L", format, "belowMinimum");
                    assertEquals(2, DiagnosticCollector.collect(graph).size());
                    assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
                }
            }
        }
    }

    @Test
    void distinctProfilesAreScopedToUnitsAndMacroMatchesDirectWhileUnknownDoesNotInventRange() throws Exception {
        final var same64 = CppTargetDataModel.DEFAULT.withFloatingProfile(new CppFloatingProfile(
            CppFloatingFormat.BINARY32, CppFloatingFormat.BINARY64, CppFloatingFormat.BINARY64));
        final var unknown = CppTargetDataModel.DEFAULT.withFloatingProfile(new CppFloatingProfile(
            CppFloatingFormat.BINARY32, CppFloatingFormat.BINARY64, CppFloatingFormat.UNKNOWN));
        final var models = List.of(CppTargetDataModel.DEFAULT, CppTargetDataModel.ILP32, same64, unknown);
        final String text = "#define X 9007199254740993.0L\nint direct() { return 9007199254740993.0L; }\n"
            + "int macro() { return X; }\nint ordinary() { return 1.0; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var inputs = models.stream().map(model -> new Parser.ProjectInput(new StringSource("same.cpp", text),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model))).toList();
            final var original = parser.parseProjectUnits(inputs);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var units = assertInstanceOf(Project.class, graph.root()).translationUnits();
                final var longTypes = new java.util.ArrayList<ComputedType>();
                final var doubles = new java.util.ArrayList<ComputedType>();
                for (int i = 0; i < units.size(); i++) {
                    final var unit = units.get(i);
                    final var model = models.get(i);
                    assertEquals(model, CppTargetModels.forUnit(graph, unit));
                    final var literals = unit.functions().stream().map(fn -> assertInstanceOf(FloatingLiteral.class,
                        assertInstanceOf(Return.class, fn.body().statements().getFirst()).expression().orElseThrow())).toList();
                    final var direct = literals.getFirst();
                    final var macro = literals.get(1);
                    assertEquals(direct.spelling(), macro.spelling());
                    assertEquals("X", CppMacroArgumentCountStatementTest.text(text, macro));
                    final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, macro, Relation.HAS_MACRO_EXPANSION);
                    final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                    final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                    assertEquals(macro.spelling(), CppMacroArgumentCountStatementTest.text(text, origin));
                    if (i == 3) {
                        for (final var literal : List.of(direct, macro)) {
                            assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_COEFFICIENT).isEmpty());
                            assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_EXPONENT).isEmpty());
                        }
                        longTypes.add(type(graph, direct));
                        assertSame(longTypes.getLast(), type(graph, macro));
                    } else {
                        final BigInteger coefficient = i == 2 ? BigInteger.ONE.shiftLeft(52)
                            : new BigInteger("9007199254740993").shiftLeft(10);
                        final int exp = i == 2 ? 1 : -10;
                        longTypes.add(check(graph, direct, coefficient, exp));
                        assertSame(longTypes.getLast(), check(graph, macro, coefficient, exp));
                    }
                    doubles.add(check(graph, literals.getLast(), BigInteger.ONE.shiftLeft(52), -52));
                }
                assertSame(longTypes.get(0), longTypes.get(1));
                assertNotSame(longTypes.get(0), longTypes.get(2));
                assertNotSame(longTypes.get(2), longTypes.get(3));
                assertEquals(1, doubles.stream().distinct().count());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void constantsAndTypesRemainSelectableAndDiagnosticsDoNotDependOnHost() throws Exception {
        final String text = "int f() { return 1.0f; } int bad() { return 1e99999f; } int zero() { return 0e99999f; }";
        final var constants = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CONSTANTS).build();
        final var types = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        final var syntax = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        for (final var configuration : List.of(constants, types, syntax)) {
            try (var parser = new Parser(configuration)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(text));
                final var valid = CppFloatingLiteralStatementTest.expression(graph, "f");
                final var zero = CppFloatingLiteralStatementTest.expression(graph, "zero");
                assertEquals(configuration == types, !DirectiveLifecycleChecks.targets(graph, valid, Relation.HAS_TYPE).isEmpty());
                assertEquals(configuration == constants, graph.property(valid, Properties.FLOATING_CONSTANT_COEFFICIENT).isPresent());
                assertEquals(configuration == constants, graph.property(zero, Properties.FLOATING_CONSTANT_COEFFICIENT).isPresent());
                if (configuration == constants) {
                    assertEquals(BigInteger.ZERO, graph.property(zero, Properties.FLOATING_CONSTANT_COEFFICIENT).orElseThrow());
                    assertEquals(0, graph.property(zero, Properties.FLOATING_CONSTANT_EXPONENT).orElseThrow());
                }
                assertEquals(configuration == types ? 1 : 0, DiagnosticCollector.collect(graph).size());
            }
        }
        assertThrows(IllegalArgumentException.class, () -> new CppFloatingProfile(
            CppFloatingFormat.BINARY64, CppFloatingFormat.BINARY32, CppFloatingFormat.BINARY80));
    }

    @Test
    void unknownFormatDoesNotGuessRangeOrRoundedZeroAndMalformedMetadataFailsExplicitly() throws Exception {
        final var model = CppTargetDataModel.DEFAULT.withFloatingProfile(new CppFloatingProfile(
            CppFloatingFormat.UNKNOWN, CppFloatingFormat.UNKNOWN, CppFloatingFormat.UNKNOWN));
        final var text = "int huge() { return 1e99999999999999999999999L; } int zero() { return 0e99999999999999999999999f; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("unknown.cpp", text),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                for (final String name : List.of("huge", "zero")) {
                    final var literal = CppFloatingLiteralStatementTest.expression(graph, name);
                    type(graph, literal);
                    assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_COEFFICIENT).isEmpty());
                    assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_EXPONENT).isEmpty());
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertEquals(model, CppTargetModels.forUnit(graph, assertInstanceOf(TranslationUnit.class, graph.root())));
            }
            final String json = com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original);
            final var malformed = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                json.replaceFirst("\"cppFloatFormat\"\\s*:\\s*\"UNKNOWN\"", "\"cppFloatFormat\":\"NOT_A_FORMAT\""));
            assertThrows(IllegalArgumentException.class, () -> CppTargetModels.forUnit(malformed,
                assertInstanceOf(TranslationUnit.class, malformed.root())));
        }
    }

    private static List<CppFloatingFormat> knownFormats() {
        return List.of(CppFloatingFormat.BINARY32, CppFloatingFormat.BINARY64,
            CppFloatingFormat.BINARY80, CppFloatingFormat.BINARY128);
    }

    private static CppTargetDataModel model(final CppFloatingFormat format) {
        return CppTargetDataModel.DEFAULT.withFloatingProfile(new CppFloatingProfile(format, format, format));
    }

    /** Exact decimal spelling of a dyadic rational, no host rounding or decimal approximation. */
    private static String dyadic(final BigInteger coefficient, final int exponent) {
        return exponent >= 0 ? coefficient.shiftLeft(exponent).toString() + ".0"
            : coefficient.multiply(BigInteger.valueOf(5).pow(-exponent)).toString() + "e" + exponent;
    }

    private static ComputedType type(final Graph graph, final FloatingLiteral literal) {
        final var result = assertInstanceOf(ComputedType.class,
            CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_TYPE));
        assertEquals(literal.precision().name(), result.kind().name());
        return result;
    }

    private static ComputedType check(final Graph graph, final FloatingLiteral literal,
                                      final BigInteger coefficient, final int exponent) {
        assertEquals(coefficient, graph.property(literal, Properties.FLOATING_CONSTANT_COEFFICIENT).orElseThrow());
        assertEquals(exponent, graph.property(literal, Properties.FLOATING_CONSTANT_EXPONENT).orElseThrow());
        assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
        return type(graph, literal);
    }

    private static void assertError(final Graph graph, final String text, final String name, final String physical,
                                    final String spelling, final CppFloatingFormat format, final String reason) {
        final var literal = CppFloatingLiteralStatementTest.expression(graph, name);
        assertEquals(spelling, literal.spelling());
        assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_COEFFICIENT).isEmpty());
        assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_EXPONENT).isEmpty());
        assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_TYPE).isEmpty());
        final var report = assertInstanceOf(Diagnostic.class,
            CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_DIAGNOSTIC));
        assertEquals(DiagnosticCodes.UNREPRESENTABLE_FLOATING_LITERAL, report.code());
        assertEquals(Diagnostic.Phase.SEMANTIC, report.phase());
        assertEquals(List.of(spelling, "LONG_DOUBLE", format.name(), reason), report.parameters());
        assertEquals(physical, CppMacroArgumentCountStatementTest.text(text, report));
        assertEquals(literal.fragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
    }

    private record Vector(String name, String spelling, BigInteger coefficient, int exponent) { }
}
