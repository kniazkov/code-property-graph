/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.1/2", title = "Integer Literal Types")
class CppIntegerLiteralTypesStatementTest {
    private static final Path FIXTURE = Path.of("src/test/resources/fixtures/cpp/03/literals/integer-types.cpp");

    @Test
    void exactIssueFixtureSelectsIndependentArgumentTypesEvenForUnknownCall() throws Exception {
        final String text = Files.readString(FIXTURE);
        assertEquals("int f() { log(12,12u,12L,12UL,0xffffffff); return 0; }\n", text);
        final var source = new StringSource("integer-types.cpp", text);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                final var original = parser.parse(source, TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    final var call = call(assertInstanceOf(TranslationUnit.class, graph.root()));
                    assertEquals("log", call.name());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, call, Relation.CALLS).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, call, Relation.HAS_TYPE).isEmpty());
                    final var expected = List.of(CppIntegralType.INT, CppIntegralType.UNSIGNED_INT, CppIntegralType.LONG,
                        CppIntegralType.UNSIGNED_LONG, CppIntegralType.UNSIGNED_INT);
                    final var spellings = List.of("12", "12u", "12L", "12UL", "0xffffffff");
                    final var types = new java.util.ArrayList<ComputedType>();
                    for (int i = 0; i < expected.size(); i++) {
                        final var literal = assertInstanceOf(IntegerLiteral.class, call.arguments().get(i));
                        assertEquals(spellings.get(i), literal.spelling());
                        assertEquals(i == 4 ? BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE) : BigInteger.valueOf(12),
                            literal.exactValue());
                        final var range = literal.fragment().orElseThrow();
                        assertEquals(spellings.get(i), text.substring(range.begin().offset(), range.end().offset()));
                        types.add(checkType(graph, literal, expected.get(i), model));
                        if (i == 0) {
                            assertEquals(12, graph.property(literal, Properties.CONSTANT_VALUE).orElseThrow());
                        } else {
                            assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
                        }
                    }
                    assertSame(types.get(1), types.get(4)); // same type even when the magnitude is wide
                    assertEquals(4, types.stream().distinct().count());
                    final var returned = assertInstanceOf(com.kniazkov.cpg.tree.Return.class,
                        assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst().body().statements().getLast());
                    assertSame(types.getFirst(), checkType(graph,
                        assertInstanceOf(IntegerLiteral.class, returned.expression().orElseThrow()), CppIntegralType.INT, model));
                }
            }
        }
    }

    @Test
    void boundaryTableDistinguishesDecimalVersusHexOctalAndEqualWidthRanks() throws Exception {
        final var vectors = List.of(
            new Vector("2147483647", CppIntegralType.INT, CppIntegralType.INT),
            new Vector("2147483648", null, CppIntegralType.LONG),
            new Vector("0x80000000", CppIntegralType.UNSIGNED_INT, CppIntegralType.UNSIGNED_INT),
            new Vector("020000000000", CppIntegralType.UNSIGNED_INT, CppIntegralType.UNSIGNED_INT),
            new Vector("4294967295", null, CppIntegralType.LONG),
            new Vector("0xffffffff", CppIntegralType.UNSIGNED_INT, CppIntegralType.UNSIGNED_INT),
            new Vector("4294967295u", CppIntegralType.UNSIGNED_INT, CppIntegralType.UNSIGNED_INT),
            new Vector("4294967296u", null, CppIntegralType.UNSIGNED_LONG),
            new Vector("2147483648L", CppIntegralType.UNSIGNED_LONG, CppIntegralType.LONG),
            new Vector("0xffffffffL", CppIntegralType.UNSIGNED_LONG, CppIntegralType.LONG),
            new Vector("4294967295UL", CppIntegralType.UNSIGNED_LONG, CppIntegralType.UNSIGNED_LONG),
            new Vector("0x100000000", null, CppIntegralType.LONG),
            new Vector("0x8000000000000000", null, CppIntegralType.UNSIGNED_LONG),
            new Vector("9223372036854775808L", null, CppIntegralType.UNSIGNED_LONG),
            new Vector("18446744073709551615UL", null, CppIntegralType.UNSIGNED_LONG),
            new Vector("18446744073709551616UL", null, null),
            new Vector("9223372036854775808", null, null),
            new Vector("0u", CppIntegralType.UNSIGNED_INT, CppIntegralType.UNSIGNED_INT));
        final var text = new StringBuilder();
        for (int i = 0; i < vectors.size(); i++) {
            final var v = vectors.get(i);
            text.append("int f").append(i).append("() { return ").append(v.spelling()).append("; }\n");
        }
        text.append("int tail() { return 0; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                final var original = parser.parse(new StringSource("boundaries.cpp", text.toString()),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    assertEquals(vectors.stream().filter(v -> (model == CppTargetDataModel.ILP32
                        ? v.ilp32() : v.lp64()) == null).count(), DiagnosticCollector.collect(graph).size());
                    for (int i = 0; i < vectors.size(); i++) {
                        final var v = vectors.get(i);
                        final var literal = DirectiveLifecycleChecks.value(graph, "f" + i);
                        assertEquals(v.spelling(), literal.spelling());
                        final var range = literal.fragment().orElseThrow();
                        assertEquals(v.spelling(), text.substring(range.begin().offset(), range.end().offset()));
                        final var type = model == CppTargetDataModel.ILP32 ? v.ilp32() : v.lp64();
                        if (type == null) {
                            assertTrue(CppIntegralType.forNode(graph, literal).isEmpty());
                            assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_TYPE).isEmpty());
                            final var report = assertInstanceOf(com.kniazkov.cpg.tree.Diagnostic.class,
                                CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_DIAGNOSTIC));
                            assertEquals(com.kniazkov.cpg.analysis.DiagnosticCodes.UNREPRESENTABLE_INTEGER_LITERAL, report.code());
                            assertEquals(literal.spelling(), report.parameters().getFirst());
                        } else {
                            checkType(graph, literal, type, model);
                        }
                        if (type == CppIntegralType.INT && literal.property(Properties.VALUE).isPresent()) {
                            assertEquals(literal.value(), graph.property(literal, Properties.CONSTANT_VALUE).orElseThrow());
                        } else {
                            assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
                        }
                    }
                    assertEquals(0, graph.property(DirectiveLifecycleChecks.value(graph, "tail"), Properties.CONSTANT_VALUE).orElseThrow());
                }
            }
        }
    }

    @Test
    void directAndMacroTypeIdentityAndTargetSpecificLayoutsSurviveProjectJson() throws Exception {
        final String text = "#define U 12u\n#define L 12L\n#define HEX 0xffffffff\n"
            + "int f() { log(12, U, L, 12UL, HEX, 12u, 12L); return 0; }\n";
        final var model16 = new CppTargetDataModel(8, 16, 16, 32, 32, true);
        final var models = List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, model16);
        try (var parser = new Parser(Language.CPP03)) {
            final var inputs = models.stream().map(model -> new Parser.ProjectInput(new StringSource("same.cpp", text),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model))).toList();
            final var original = parser.parseProjectUnits(inputs);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var units = assertInstanceOf(com.kniazkov.cpg.tree.Project.class, graph.root()).translationUnits();
                final var intTypes = new java.util.ArrayList<ComputedType>();
                final var unsignedTypes = new java.util.ArrayList<ComputedType>();
                final var longTypes = new java.util.ArrayList<ComputedType>();
                for (int n = 0; n < units.size(); n++) {
                    final var call = call(units.get(n));
                    final var model = models.get(n);
                    final var expected = List.of(CppIntegralType.INT, CppIntegralType.UNSIGNED_INT, CppIntegralType.LONG,
                        CppIntegralType.UNSIGNED_LONG, n == 2 ? CppIntegralType.UNSIGNED_LONG : CppIntegralType.UNSIGNED_INT,
                        CppIntegralType.UNSIGNED_INT, CppIntegralType.LONG);
                    final var types = new java.util.ArrayList<ComputedType>();
                    for (int i = 0; i < expected.size(); i++) {
                        final var literal = assertInstanceOf(IntegerLiteral.class, call.arguments().get(i));
                        types.add(checkType(graph, literal, expected.get(i), model));
                        if (List.of(1, 2, 4).contains(i)) {
                            final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_MACRO_EXPANSION);
                            final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                            assertEquals(literal.spelling(), DirectiveLifecycleChecks.name(graph, token));
                            final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                            final var range = origin.fragment().orElseThrow();
                            assertEquals(literal.spelling(), text.substring(range.begin().offset(), range.end().offset()));
                        }
                    }
                    assertSame(types.get(1), types.get(5));
                    assertSame(types.get(2), types.get(6));
                    assertNotSame(types.get(0), types.get(2)); // rank differs even with equal width
                    assertNotSame(types.get(1), types.get(3));
                    intTypes.add(types.get(0));
                    unsignedTypes.add(types.get(1));
                    longTypes.add(types.get(2));
                }
                assertSame(intTypes.get(0), intTypes.get(1));
                assertSame(unsignedTypes.get(0), unsignedTypes.get(1));
                assertNotSame(intTypes.get(0), intTypes.get(2));
                assertNotSame(unsignedTypes.get(0), unsignedTypes.get(2));
                assertNotSame(longTypes.get(0), longTypes.get(1));
                assertSame(longTypes.get(0), longTypes.get(2));
            }
        }
    }

    @Test
    void syntaxAndConstantOnlyDoNotFabricateTypesAndUnsupportedArithmeticStaysUnknown() throws Exception {
        final var source = new StringSource("syntax.cpp", "int f() { return 0u + 1; }\nint tail() { return 0; }\n");
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(com.kniazkov.cpg.analysis.AnalysisResult.CONSTANTS).build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
                final var sum = assertInstanceOf(com.kniazkov.cpg.tree.Addition.class, DirectiveLifecycleChecks.expression(graph, "f"));
                final var zero = assertInstanceOf(IntegerLiteral.class, sum.left());
                assertEquals(BigInteger.ZERO, zero.exactValue());
                assertTrue(graph.property(zero, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(graph.property(sum, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, sum, Relation.HAS_TYPE).isEmpty());
                // Selected passes alone may attach types.
                if (configuration.analysisResults(java.util.Set.of(com.kniazkov.cpg.analysis.AnalysisResult.HAS_TYPE,
                    com.kniazkov.cpg.analysis.AnalysisResult.CONSTANTS, com.kniazkov.cpg.analysis.AnalysisResult.DIAGNOSTICS))
                    .contains(com.kniazkov.cpg.analysis.AnalysisResult.HAS_TYPE)) {
                    checkType(graph, zero, CppIntegralType.UNSIGNED_INT, CppTargetDataModel.DEFAULT);
                } else {
                    assertTrue(DirectiveLifecycleChecks.targets(graph, zero, Relation.HAS_TYPE).isEmpty());
                }
            }
        }
    }

    @Test
    void wideTargetIntCanBeSelectedWithoutNarrowingExistingConstantRepresentation() throws Exception {
        final var model = new CppTargetDataModel(8, 16, 64, 64, 64, true);
        final var input = new StringSource("wide-int.cpp", "int a() { return 9223372036854775807; }\n"
            + "int b() { return 0xFFFFFFFFFFFFFFFF; }\nint c() { return 1L; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(input,
                TranslationUnitOptions.DEFAULT.withCppDataModel(model)));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var a = DirectiveLifecycleChecks.value(graph, "a");
            final var b = DirectiveLifecycleChecks.value(graph, "b");
            final var c = DirectiveLifecycleChecks.value(graph, "c");
            assertEquals(BigInteger.ONE.shiftLeft(63).subtract(BigInteger.ONE), a.exactValue());
            assertEquals(BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE), b.exactValue());
            final var intType = checkType(graph, a, CppIntegralType.INT, model);
            final var unsignedType = checkType(graph, b, CppIntegralType.UNSIGNED_INT, model);
            final var longType = checkType(graph, c, CppIntegralType.LONG, model);
            assertNotSame(intType, longType);
            assertNotSame(unsignedType, longType);
            assertTrue(graph.property(a, Properties.CONSTANT_VALUE).isEmpty());
            assertTrue(graph.property(b, Properties.CONSTANT_VALUE).isEmpty());
            assertTrue(graph.property(c, Properties.CONSTANT_VALUE).isEmpty());
        }
    }

    private static NamedCall call(final TranslationUnit unit) {
        return assertInstanceOf(NamedCall.class,
            assertInstanceOf(ExpressionStatement.class, unit.functions().getFirst().body().statements().getFirst())
                .expression().orElseThrow());
    }

    private static ComputedType checkType(final Graph graph, final IntegerLiteral literal, final CppIntegralType expected,
                                          final CppTargetDataModel model) {
        final var type = assertInstanceOf(ComputedType.class,
            CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_TYPE));
        assertEquals(expected.name(), type.kind().name());
        assertEquals(expected, CppIntegralType.forNode(graph, literal).orElseThrow());
        assertEquals(expected.layout(model).orElseThrow(), CppIntegralType.layoutForNode(graph, literal).orElseThrow());
        return type;
    }

    private record Vector(String spelling, CppIntegralType ilp32, CppIntegralType lp64) {
    }
}
