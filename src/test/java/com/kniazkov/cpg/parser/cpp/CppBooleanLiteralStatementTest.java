/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.5/0", title = "Boolean Literals")
class CppBooleanLiteralStatementTest {

    @Test
    void exactIssueExampleHasTwoDistinctValuesWithTheSameBoolType() throws Exception {
        final String input = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/boolean-literals.cpp"));
        assertEquals("bool f() { return true; } bool g() { return false; }\n", input);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("boolean.cpp", input));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var yes = literal(graph, "f", true);
                final var no = literal(graph, "g", false);
                assertNotSame(yes, no);
                assertSame(type(graph, yes), type(graph, no));
                assertEquals("true", CppMacroArgumentCountStatementTest.text(input, yes));
                assertEquals("false", CppMacroArgumentCountStatementTest.text(input, no));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void directAndMacroLiteralsRetainTokenOriginAndPhysicalRanges() throws Exception {
        final String input = "#define F false\nbool direct() { return false; }\nbool macro() { return F; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("boolean-macro.cpp", input));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var direct = literal(graph, "direct", false);
                final var macro = literal(graph, "macro", false);
                assertSame(type(graph, direct), type(graph, macro));
                assertTrue(DirectiveLifecycleChecks.targets(graph, direct, Relation.HAS_MACRO_EXPANSION).isEmpty());
                assertEquals("false", CppMacroArgumentCountStatementTest.text(input, direct));
                assertEquals("F", CppMacroArgumentCountStatementTest.text(input, macro));
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, macro, Relation.HAS_MACRO_EXPANSION);
                final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                assertEquals("false", DirectiveLifecycleChecks.name(graph, token));
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("false", CppMacroArgumentCountStatementTest.text(input, origin));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void literalValueAndDerivedConstantAreIndependentOfRequestedTypeAnalysis() throws Exception {
        final var configurations = List.of(
            ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CONSTANTS).build());
        for (int index = 0; index < configurations.size(); index++) {
            try (var parser = new Parser(configurations.get(index))) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse("bool f() { return false; }"));
                final var no = assertInstanceOf(BooleanLiteral.class, DirectiveLifecycleChecks.expression(graph, "f"));
                assertFalse(no.value());
                assertEquals(index == 1, !DirectiveLifecycleChecks.targets(graph, no, Relation.HAS_TYPE).isEmpty());
                assertEquals(index == 2, graph.property(no, Properties.BOOLEAN_CONSTANT_VALUE).isPresent());
                if (index == 2) {
                    assertFalse(graph.property(no, Properties.BOOLEAN_CONSTANT_VALUE).orElseThrow());
                }
            }
        }
    }

    @Test
    void malformedConditionalKeepsBooleanOperandsAndRecoversAtTheNextFunction() throws Exception {
        final String input = "bool bad() { return true ? false : ; } bool tail() { return false; }";
        final var source = new StringSource("boolean-error.cpp", input);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var choice = assertInstanceOf(Conditional.class, DirectiveLifecycleChecks.expression(graph, "bad"));
                assertTrue(assertInstanceOf(BooleanLiteral.class, choice.condition()).value());
                assertFalse(assertInstanceOf(BooleanLiteral.class, choice.whenTrue()).value());
                final var error = assertInstanceOf(ErrorExpression.class, choice.whenFalse());
                assertEquals("missingExpression", error.code());
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(1, reports.size());
                assertEquals("missingExpression", reports.getFirst().code());
                final var offset = source.positionAt(input.indexOf(";"));
                assertEquals(offset, reports.getFirst().fragment().orElseThrow().begin());
                assertEquals(offset, reports.getFirst().fragment().orElseThrow().end());
                assertTrue(DirectiveLifecycleChecks.targets(graph, choice, Relation.HAS_TYPE).isEmpty());
                literal(graph, "tail", false);
            }
        }
    }

    @Test
    void booleanFactoryRequiresAnActualBooleanIncludingFalse() {
        final var builder = BooleanLiteral.TYPE.builder();
        assertFalse(builder.valid());
        assertThrows(IllegalStateException.class, builder::create);
        assertFalse(builder.setProperty(Properties.VALUE, 0));
        assertFalse(builder.valid());
        assertTrue(builder.setProperty(Properties.BOOLEAN_VALUE, false));
        assertTrue(builder.valid());
        assertFalse(assertInstanceOf(BooleanLiteral.class, builder.create()).value());
    }

    @Test
    void booleanLiteralIsNotAnAddressableLvalue() throws Exception {
        new CppAddressOfTest().invalidAddressOfLiteralRetainsSyntaxPhysicalRangeProvenanceAndFollowingExpression();
    }

    static BooleanLiteral literal(final Graph graph, final String name, final boolean value) {
        final var result = assertInstanceOf(BooleanLiteral.class, DirectiveLifecycleChecks.expression(graph, name));
        assertEquals(value, result.value());
        assertEquals(Boolean.toString(value), result.spelling());
        assertEquals(value, graph.property(result, Properties.BOOLEAN_CONSTANT_VALUE).orElseThrow());
        assertTrue(graph.property(result, Properties.VALUE).isEmpty());
        assertTrue(graph.property(result, Properties.CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(result, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        assertEquals(ComputedType.Kind.BOOL, type(graph, result).kind());
        return result;
    }

    static ComputedType type(final Graph graph, final BooleanLiteral literal) {
        return assertInstanceOf(ComputedType.class,
            CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_TYPE));
    }
}
