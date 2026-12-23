/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Subtraction;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.1/4", title = "Unsigned Arithmetic")
class CppUnsignedArithmeticStatementTest {
    private static final BigInteger MAX32 = BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE);
    private static final BigInteger MAX64 = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
    private static final CppIntegralType UINT = CppIntegralType.UNSIGNED_INT;
    private static final CppIntegralType ULONG = CppIntegralType.UNSIGNED_LONG;

    @Test
    void exactIssueFixtureWrapsMaximumPlusOneAndKeepsSyntaxAndType() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/unsigned-arithmetic.cpp"));
        assertEquals("int f() { log(0xffffffffU + 1U); return 0; }\n", text);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                final var original = parser.parse(new StringSource("unsigned-arithmetic.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var statements = assertInstanceOf(TranslationUnit.class, graph.root())
                        .functions().getFirst().body().statements();
                    final var call = assertInstanceOf(NamedCall.class,
                        assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow());
                    final var sum = assertInstanceOf(Addition.class, call.arguments().getFirst());
                    final var left = assertInstanceOf(IntegerLiteral.class, sum.left());
                    final var right = assertInstanceOf(IntegerLiteral.class, sum.right());
                    assertEquals(MAX32, left.exactValue());
                    assertEquals(BigInteger.ONE, right.exactValue());
                    assertEquals("0xffffffffU", written(text, left));
                    assertEquals("1U", written(text, right));
                    assertEquals("0xffffffffU + 1U", written(text, sum));
                    final var type = check(graph, sum, UINT, model, BigInteger.ZERO);
                    assertSame(type, check(graph, left, UINT, model, MAX32));
                    assertSame(type, check(graph, right, UINT, model, BigInteger.ONE));
                    assertTrue(sum.property(Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
                    assertTrue(sum.property(Properties.EXACT_INTEGER_VALUE).isEmpty());
                    assertTrue(graph.property(call, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
                    final var tail = assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow();
                    assertEquals(0, graph.property(tail, Properties.CONSTANT_VALUE).orElseThrow());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void subtractionProductUnaryNegationAndNestedOperationsUseTargetWidth() throws Exception {
        final String text = "int sub() { return 0U - 1U; }\n"
            + "int mul() { return 0xffffffffU * 2U; }\n"
            + "int neg() { return -1U; }\n"
            + "int nested() { return (0U - 1U) + 1U; }\n"
            + "int longsum() { return 4294967295UL + 1UL; }\n"
            + "int longsub() { return 0UL - 1UL; }\n"
            + "int longmul() { return 4294967295UL * 4294967295UL; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                final var original = parser.parse(new StringSource("widths.cpp", text),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final BigInteger modulus = BigInteger.ONE.shiftLeft(model.longBits());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    check(graph, assertInstanceOf(Subtraction.class, expression(graph, "sub")), UINT, model, MAX32);
                    check(graph, assertInstanceOf(Multiplication.class, expression(graph, "mul")), UINT, model,
                        MAX32.subtract(BigInteger.ONE));
                    check(graph, assertInstanceOf(Negation.class, expression(graph, "neg")), UINT, model, MAX32);
                    final var nested = assertInstanceOf(Addition.class, expression(graph, "nested"));
                    final var group = assertInstanceOf(Grouping.class, nested.left());
                    check(graph, group, UINT, model, MAX32);
                    check(graph, group.expression(), UINT, model, MAX32);
                    check(graph, nested, UINT, model, BigInteger.ZERO);
                    check(graph, expression(graph, "longsum"), ULONG, model, MAX32.add(BigInteger.ONE).mod(modulus));
                    check(graph, expression(graph, "longsub"), ULONG, model, modulus.subtract(BigInteger.ONE));
                    check(graph, expression(graph, "longmul"), ULONG, model, MAX32.multiply(MAX32).mod(modulus));
                }
            }
            final var wide = CppTargetDataModel.LP64;
            final var original = parser.parse(new StringSource("wide.cpp",
                "int sum() { return 18446744073709551615UL + 1UL; }\n"
                    + "int mul() { return 18446744073709551615UL * 2UL; }\n"
                    + "int sub() { return 0UL - 1UL; }\n"),
                TranslationUnitOptions.DEFAULT.withCppDataModel(wide));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                check(graph, expression(graph, "sum"), ULONG, wide, BigInteger.ZERO);
                check(graph, expression(graph, "mul"), ULONG, wide, MAX64.subtract(BigInteger.ONE));
                check(graph, expression(graph, "sub"), ULONG, wide, MAX64);
            }
        }
    }

    @Test
    void customWidthAndMixedUnitsDoNotDependOnHostIntegersOrPreprocessingArithmetic() throws Exception {
        final var model16 = new CppTargetDataModel(8, 16, 16, 32, 32, true);
        final var model64 = new CppTargetDataModel(8, 16, 64, 64, 64, true);
        final var text = "#if (65535U + 1U) == 65536U\n"
            + "int sum() { return 65535U + 1U; }\n"
            + "int sub() { return 0U - 1U; }\n"
            + "int signedBoundary() { return (32767 + 1) - 1; }\n#endif\n";
        final var models = List.of(model16, CppTargetDataModel.LP64, model64);
        try (var parser = new Parser(Language.CPP03)) {
            final var inputs = models.stream().map(model -> new Parser.ProjectInput(new StringSource("same.cpp", text),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model))).toList();
            final var original = parser.parseProjectUnits(inputs);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var units = assertInstanceOf(com.kniazkov.cpg.tree.Project.class, graph.root()).translationUnits();
                assertEquals(3, units.size());
                final var types = new java.util.ArrayList<ComputedType>();
                for (int i = 0; i < units.size(); i++) {
                    final var model = models.get(i);
                    final var unit = units.get(i);
                    assertEquals(3, unit.functions().size()); // #if is independently 64-bit
                    types.add(check(graph, returned(unit, 0), UINT, model, i == 0 ? BigInteger.ZERO : BigInteger.valueOf(65536)));
                    check(graph, returned(unit, 1), UINT, model,
                        BigInteger.ONE.shiftLeft(model.intBits()).subtract(BigInteger.ONE));
                    final var signed = returned(unit, 2);
                    if (i == 0) {
                        absent(graph, signed);
                    } else {
                        assertEquals(32767, graph.property(signed, Properties.CONSTANT_VALUE).orElseThrow());
                    }
                }
                assertEquals(3, types.stream().distinct().count());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void directAndGeneratedOperandsHaveEqualValuesTypeIdentityAndDistinctProvenance() throws Exception {
        final String text = "#define MAX 0xffffffffU\n#define WRAP(x) x + 1U\n"
            + "int direct() { return 0xffffffffU + 1U; }\n"
            + "int generated() { return WRAP(MAX); }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("macro.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var direct = assertInstanceOf(Addition.class, expression(graph, "direct"));
                final var generated = assertInstanceOf(Addition.class, expression(graph, "generated"));
                final var type = check(graph, direct, UINT, CppTargetDataModel.DEFAULT, BigInteger.ZERO);
                assertSame(type, check(graph, generated, UINT, CppTargetDataModel.DEFAULT, BigInteger.ZERO));
                assertEquals("0xffffffffU + 1U", written(text, direct));
                assertEquals("WRAP(MAX)", written(text, generated));
                assertTrue(DirectiveLifecycleChecks.targets(graph, direct.left(), Relation.HAS_MACRO_EXPANSION).isEmpty());
                final var left = assertInstanceOf(IntegerLiteral.class, generated.left());
                assertEquals("0xffffffffU", left.spelling());
                assertSame(type, check(graph, left, UINT, CppTargetDataModel.DEFAULT, MAX32));
                final var expansions = DirectiveLifecycleChecks.targets(graph, left, Relation.HAS_MACRO_EXPANSION);
                assertFalse(expansions.isEmpty());
                assertTrue(expansions.stream().flatMap(e -> DirectiveLifecycleChecks.targets(graph, e, Relation.HAS_MACRO_TOKEN).stream())
                    .anyMatch(t -> DirectiveLifecycleChecks.name(graph, t).equals("0xffffffffU")
                        && !DirectiveLifecycleChecks.targets(graph, t, Relation.MACRO_TOKEN_ORIGIN).isEmpty()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void errorsUnknownOperandsAndMixedRanksNeverFabricateUnsignedOrSignedConstants() throws Exception {
        final String text = "int overflow() { return (2147483647 + 1) - 1; }\n"
            + "int unknown() { return missing() * 0U; }\n"
            + "int mixed() { return 1 + 1U; }\n"
            + "int ranks() { return 1U + 1UL; }\n"
            + "int invalid() { return 18446744073709551616UL + 1UL; }\n"
            + "int tail() { return 0U; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("errors.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                for (final var name : List.of("overflow", "unknown", "mixed", "ranks", "invalid")) {
                    absent(graph, expression(graph, name));
                }
                for (final var name : List.of("unknown", "mixed", "ranks", "invalid")) {
                    assertTrue(DirectiveLifecycleChecks.targets(graph, expression(graph, name), Relation.HAS_TYPE).isEmpty());
                }
                final var invalid = assertInstanceOf(Addition.class, expression(graph, "invalid"));
                final var literal = assertInstanceOf(IntegerLiteral.class, invalid.left());
                final var report = assertInstanceOf(com.kniazkov.cpg.tree.Diagnostic.class,
                    CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_DIAGNOSTIC));
                assertEquals(DiagnosticCodes.UNREPRESENTABLE_INTEGER_LITERAL, report.code());
                assertEquals("18446744073709551616UL", written(text, report));
                assertEquals(literal.fragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
                assertEquals(List.of(report), DiagnosticCollector.collect(graph));
                absent(graph, literal);
                check(graph, expression(graph, "tail"), UINT, CppTargetDataModel.DEFAULT, BigInteger.ZERO);
            }
        }
    }

    @Test
    void selectiveConstantAndTypePassesRemainIndependentAndSyntaxOnlyHasNeither() throws Exception {
        final String text = "int f() { return 0xffffffffU + 1U; }";
        final var constants = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CONSTANTS).build();
        final var types = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        final var syntax = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        for (final var config : List.of(constants, types, syntax)) {
            try (var parser = new Parser(config)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(text));
                final var sum = assertInstanceOf(Addition.class, expression(graph, "f"));
                assertEquals(config == constants, graph.property(sum, Properties.UNSIGNED_CONSTANT_VALUE).isPresent());
                if (config == constants) {
                    assertEquals(BigInteger.ZERO, graph.property(sum, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
                }
                assertEquals(config == types, CppIntegralType.forNode(graph, sum).isPresent());
                if (config == types) {
                    assertEquals(UINT, CppIntegralType.forNode(graph, sum).orElseThrow());
                }
                assertTrue(graph.property(sum, Properties.CONSTANT_VALUE).isEmpty());
            }
        }
    }

    private static Node expression(final Graph graph, final String name) {
        return DirectiveLifecycleChecks.expression(graph, name);
    }

    private static Node returned(final TranslationUnit unit, final int index) {
        return assertInstanceOf(Return.class, unit.functions().get(index).body().statements().getFirst())
            .expression().orElseThrow();
    }

    private static String written(final String text, final Node node) {
        final var range = node.fragment().orElseThrow();
        return text.substring(range.begin().offset(), range.end().offset());
    }

    private static void absent(final Graph graph, final Node node) {
        assertTrue(graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(node, Properties.CONSTANT_VALUE).isEmpty());
    }

    private static ComputedType check(final Graph graph, final Node node, final CppIntegralType kind,
                                      final CppTargetDataModel model, final BigInteger number) {
        assertEquals(number, graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
        assertTrue(graph.property(node, Properties.CONSTANT_VALUE).isEmpty());
        assertEquals(kind, CppIntegralType.forNode(graph, node).orElseThrow());
        assertEquals(kind.layout(model).orElseThrow(), CppIntegralType.layoutForNode(graph, node).orElseThrow());
        return assertInstanceOf(ComputedType.class, CppFunctionMacroExpansionStatementTest.only(graph, node, Relation.HAS_TYPE));
    }
}
