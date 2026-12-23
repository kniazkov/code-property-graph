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
import com.kniazkov.cpg.analysis.DiagnosticMessages;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.1/3", title = "Unrepresentable Integer Literal")
class CppUnrepresentableIntegerStatementTest {
    private static final String CODE = DiagnosticCodes.UNREPRESENTABLE_INTEGER_LITERAL;
    private static final String OVER64 = "18446744073709551616UL";

    @Test
    void exactIssueFixturePreservesUnrepresentableMagnitudeAndFollowingReturnAfterJson() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/unrepresentable-integer.cpp"));
        assertEquals("int f() { log(" + OVER64 + "); return 4; }\n", text);
        final var source = new StringSource("unrepresentable.cpp", text);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source, TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.LP64));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var statements = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst().body().statements();
                final var call = assertInstanceOf(NamedCall.class,
                    assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow());
                final var literal = assertInstanceOf(IntegerLiteral.class, call.arguments().getFirst());
                assertEquals(BigInteger.ONE.shiftLeft(64), literal.exactValue());
                assertEquals(OVER64, literal.spelling());
                assertEquals(BigInteger.ONE.shiftLeft(64), literal.property(Properties.EXACT_INTEGER_VALUE).orElseThrow());
                assertTrue(literal.property(Properties.VALUE).isEmpty());
                assertThrows(ArithmeticException.class, literal::value);
                final var report = checkReport(graph, literal, source, OVER64, "UNSIGNED_LONG", CppTargetDataModel.LP64);
                assertEquals(List.of(report), DiagnosticCollector.collect(graph));
                assertEquals("Integer literal " + OVER64 + " is not representable by any candidate type (UNSIGNED_LONG; int: 32 bits, long: 64 bits)",
                    DiagnosticMessages.forLocale(Locale.ENGLISH).format(report));
                assertEquals("Целый литерал " + OVER64 + " не представим ни одним допустимым типом (UNSIGNED_LONG; int: 32 бит, long: 64 бит)",
                    DiagnosticMessages.forLocale(Locale.forLanguageTag("ru")).format(report));
                assertTrue(graph.property(call, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, call, Relation.HAS_TYPE).isEmpty());
                final var returned = assertInstanceOf(IntegerLiteral.class,
                    assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow());
                assertEquals(4, returned.value());
                assertEquals(4, graph.property(returned, Properties.CONSTANT_VALUE).orElseThrow());
                CppIntegerLiteralFormsStatementTest.assertInt(graph, returned);
            }
        }
    }

    @Test
    void maximumAndOnePastEachTargetAndDecimalWithoutSuffixFollowCandidateSpecificPolicy() throws Exception {
        final var cases = List.of(
            new Vector("12", "", true, true),
            new Vector("4294967295UL", "", true, true),
            new Vector("4294967296UL", "UNSIGNED_LONG", false, true),
            new Vector("18446744073709551615UL", "UNSIGNED_LONG", false, true),
            new Vector(OVER64, "UNSIGNED_LONG", false, false),
            new Vector("2147483647", "", true, true),
            new Vector("2147483648", "INT, LONG", false, true),
            new Vector("9223372036854775807", "INT, LONG", false, true),
            new Vector("9223372036854775808", "INT, LONG", false, false),
            new Vector("0xffffffffffffffff", "INT, UNSIGNED_INT, LONG, UNSIGNED_LONG", false, true),
            new Vector("0x10000000000000000", "INT, UNSIGNED_INT, LONG, UNSIGNED_LONG", false, false),
            new Vector("18446744073709551616U", "UNSIGNED_INT, UNSIGNED_LONG", false, false),
            new Vector("18446744073709551616L", "LONG, UNSIGNED_LONG", false, false));
        final var text = new StringBuilder();
        for (int i = 0; i < cases.size(); i++) {
            text.append("int f").append(i).append("() { return ").append(cases.get(i).spelling()).append("; }\n");
        }
        final var source = new StringSource("limits.cpp", text.toString());
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                final var original = parser.parse(source, TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    int expected = 0;
                    for (int i = 0; i < cases.size(); i++) {
                        final var v = cases.get(i);
                        final var literal = DirectiveLifecycleChecks.value(graph, "f" + i);
                        assertEquals(v.spelling(), literal.spelling());
                        assertEquals(CppIntegerLiteralForm.parse(v.spelling()).magnitude(), literal.exactValue());
                        final boolean valid = model == CppTargetDataModel.ILP32 ? v.ilp32() : v.lp64();
                        if (valid) {
                            assertEquals(1, DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_TYPE).size());
                            assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_DIAGNOSTIC).isEmpty());
                        } else {
                            expected++;
                            checkReport(graph, literal, source, v.spelling(), v.candidates(), model);
                        }
                    }
                    assertEquals(expected, DiagnosticCollector.collect(graph).size());
                }
            }
        }
    }

    @Test
    void macroAndVeryLongMagnitudeDoNotBecomeZeroOrFabricateEnclosingArithmetic() throws Exception {
        final String corpus = Files.readString(Path.of("specifications/cpp/03/tests/2.13.1-3/t_2_13_1_3_002.fail.cpp"));
        final String corpusNumber = PreprocessingLexer.lex(new StringSource(corpus)).stream()
            .filter(t -> t.kind() == PreprocessingLexer.Kind.NUMBER && t.spelling().endsWith("ul"))
            .findFirst().orElseThrow().spelling();
        assertTrue(new BigInteger(corpusNumber.substring(0, corpusNumber.length() - 2)).bitLength() > 64);
        // Reuse the corpus literal itself in a supported expression, independently of declaration grammar.
        final String huge = "9".repeat(1024) + "UL";
        final String text = "#define BIG " + OVER64 + "\n#define HUGE " + huge + "\n"
            + "int direct() { return " + OVER64 + " + 1; }\nint macro() { return BIG + 1; }\n"
            + "int longSource() { return " + corpusNumber + "; }\nint huge() { return HUGE; }\nint tail() { return 4; }\n";
        final var source = new StringSource("macro-wide.cpp", text);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertEquals(4, DiagnosticCollector.collect(graph).size());
                for (final String name : List.of("direct", "macro")) {
                    final var sum = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(graph, name));
                    final var literal = assertInstanceOf(IntegerLiteral.class, sum.left());
                    assertEquals(BigInteger.ONE.shiftLeft(64), literal.exactValue());
                    assertEquals(OVER64, literal.spelling());
                    checkReport(graph, literal, source, name.equals("macro") ? "BIG" : OVER64, "UNSIGNED_LONG", CppTargetDataModel.LP64);
                    assertTrue(graph.property(sum, Properties.CONSTANT_VALUE).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, sum, Relation.HAS_TYPE).isEmpty());
                    assertEquals(1, graph.property(sum.right(), Properties.CONSTANT_VALUE).orElseThrow());
                    if (name.equals("macro")) {
                        final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_MACRO_EXPANSION);
                        final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                        assertEquals(OVER64, DirectiveLifecycleChecks.name(graph, token));
                        final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                        final var range = origin.fragment().orElseThrow();
                        assertEquals(OVER64, text.substring(range.begin().offset(), range.end().offset()));
                    }
                }
                final var originalCorpus = DirectiveLifecycleChecks.value(graph, "longSource");
                assertEquals(CppIntegerLiteralForm.parse(corpusNumber).magnitude(), originalCorpus.exactValue());
                checkReport(graph, originalCorpus, source, corpusNumber, "UNSIGNED_LONG", CppTargetDataModel.LP64);
                final var longLiteral = DirectiveLifecycleChecks.value(graph, "huge");
                assertEquals(new BigInteger(huge.substring(0, huge.length() - 2)), longLiteral.exactValue());
                assertEquals(huge, longLiteral.spelling());
                checkReport(graph, longLiteral, source, "HUGE", "UNSIGNED_LONG", CppTargetDataModel.LP64);
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    @Test
    void semanticReportFollowsRequestedTypePassAndThresholdWithoutChangingSyntax() throws Exception {
        final var source = new StringSource("modes.cpp", "int f() { return " + OVER64 + "; }");
        final var full = ParserConfiguration.builder(Language.CPP03).build();
        final var types = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        final var diagnostics = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DIAGNOSTICS).build();
        final var constants = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CONSTANTS).build();
        final var syntax = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        final var off = ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build();
        final var error = ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.ERROR).build();
        final var warning = ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.WARNING).build();
        for (final var config : List.of(full, types, diagnostics, constants, syntax, off, error, warning)) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var literal = DirectiveLifecycleChecks.value(graph, "f");
                    assertEquals(BigInteger.ONE.shiftLeft(64), literal.exactValue());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_TYPE).isEmpty());
                    assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
                    if (List.of(full, types, error, warning).contains(config)) {
                        checkReport(graph, literal, source, OVER64, "UNSIGNED_LONG", CppTargetDataModel.LP64);
                        assertEquals(1, DiagnosticCollector.collect(graph).size());
                    } else {
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void replayingTypePassOnPreparedGraphDoesNotDuplicateReport() throws Exception {
        final var source = new StringSource("replay.cpp", "int f() { return " + OVER64 + "; }");
        try (var parser = new Parser(Language.CPP03); var workers = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            final var initial = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var graph = com.kniazkov.cpg.analysis.GraphPassGroup.run(initial,
                List.of(new com.kniazkov.cpg.analysis.ExpressionTypePass()), workers);
            final var literal = DirectiveLifecycleChecks.value(graph, "f");
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_DIAGNOSTIC).size());
            assertEquals(1, DiagnosticCollector.collect(graph).size());
            assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_TYPE).isEmpty());
        }
    }

    @Test
    void repeatedMacroLiteralOccurrencesKeepSeparateAnchorsButOnePhysicalFinding() throws Exception {
        final var source = new StringSource("repeated.cpp", "#define TWICE(x) x + x\nint f() { return TWICE(" + OVER64 + "); }");
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var sum = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(graph, "f"));
            final var left = assertInstanceOf(IntegerLiteral.class, sum.left());
            final var right = assertInstanceOf(IntegerLiteral.class, sum.right());
            assertNotSame(left, right);
            for (final var literal : List.of(left, right)) {
                assertEquals(BigInteger.ONE.shiftLeft(64), literal.exactValue());
                checkReport(graph, literal, source, "TWICE(" + OVER64 + ")", "UNSIGNED_LONG", CppTargetDataModel.LP64);
            }
            final var findings = DiagnosticCollector.findings(graph);
            assertEquals(1, findings.size());
            assertEquals(2, findings.getFirst().anchors().size());
            assertTrue(findings.getFirst().anchors().containsAll(List.of(left, right)));
            assertTrue(graph.property(sum, Properties.CONSTANT_VALUE).isEmpty());
        }
    }

    @Test
    void inactiveStringizedAndDiscardedMacroOperandsAreNotOrdinaryLiteralFailures() throws Exception {
        final String text = "#define STR(x) #x\n#define ONE(x) x\n"
            + "#if 0\nint inactive() { return " + OVER64 + "; }\n#endif\n"
            + "const char* raw() { return STR(" + OVER64 + "); }\n"
            + "int discarded() { return ONE(" + OVER64 + ",2); }\nint tail() { return 4; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("discarded.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(List.of("preprocessing.macroArgumentCount"), diagnostics.stream().map(Diagnostic::code).toList());
                final var error = assertInstanceOf(com.kniazkov.cpg.tree.ErrorExpression.class,
                    DirectiveLifecycleChecks.expression(graph, "discarded"));
                final var recovered = assertInstanceOf(IntegerLiteral.class, error.children("recoveredArgument").getFirst());
                assertEquals(BigInteger.ONE.shiftLeft(64), recovered.exactValue());
                assertTrue(DirectiveLifecycleChecks.targets(graph, recovered, Relation.HAS_DIAGNOSTIC).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, recovered, Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.property(recovered, Properties.CONSTANT_VALUE).isEmpty());
                assertEquals(OVER64, assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class,
                    DirectiveLifecycleChecks.expression(graph, "raw")).value());
                assertEquals(4, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    private static Diagnostic checkReport(final Graph graph, final IntegerLiteral literal, final StringSource source,
                                          final String written, final String candidates, final CppTargetDataModel model) {
        assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_TYPE).isEmpty());
        assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
        final var report = assertInstanceOf(Diagnostic.class,
            CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_DIAGNOSTIC));
        assertEquals(CODE, report.code());
        assertEquals(Diagnostic.Phase.SEMANTIC, report.phase());
        assertEquals(Diagnostic.Severity.ERROR, report.severity());
        assertEquals(List.of(literal.spelling(), candidates, Integer.toString(model.intBits()), Integer.toString(model.longBits())),
            report.parameters());
        final var range = literal.fragment().orElseThrow();
        final var diagnosticRange = report.fragment().orElseThrow();
        assertEquals(source.name(), diagnosticRange.source().name());
        assertEquals(range.begin(), diagnosticRange.begin());
        assertEquals(range.end(), diagnosticRange.end());
        assertEquals(written, source.text().substring(range.begin().offset(), range.end().offset()));
        return report;
    }

    private record Vector(String spelling, String candidates, boolean ilp32, boolean lp64) {
    }
}
