/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Properties;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.1/6", title = "The bool Type",
    missing = {"T1/T2: actual integral promotions true to int 1 and false to int 0 (task #465)"})
class CppBoolTypeStatementTest {
    @Test
    void modifiersOfBoolNeverCreateAnInventedTypeAndRecoveryKeepsFollowingValue() throws Exception {
        for (final String modifier : List.of("signed", "unsigned", "short", "long")) {
            final String bad = modifier + " bool";
            final String input = "int f() { " + bad + " invalid; return 0; }";
            final var source = new com.kniazkov.cpg.tree.StringSource("bool-modifier.cpp", input);
            final var strict = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(source)));
            assertEquals(bad, source.text(strict.fragment()));
            try (var parser = new Parser(Language.CPP03)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var fn = ((TranslationUnit) graph.root()).functions().getFirst();
                    final var error = assertInstanceOf(ErrorStatement.class, fn.body().statements().getFirst());
                    assertEquals("syntax.invalidTypeSpecifiers", error.code());
                    assertEquals(List.of(bad, "incompatibleTypeSpecifiers"), error.parameters());
                    assertEquals(bad + " invalid;", CppMacroArgumentCountStatementTest.text(input, error));
                    assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                    assertTrue(CppBaseTypeSpecifierTest.declarations(graph).isEmpty());
                    final var returned = assertInstanceOf(IntegerLiteral.class,
                        assertInstanceOf(com.kniazkov.cpg.tree.Return.class, fn.body().statements().getLast()).expression().orElseThrow());
                    assertEquals(0, returned.value());
                    assertEquals(0, graph.property(returned, Properties.CONSTANT_VALUE).orElseThrow());
                    final var report = DiagnosticCollector.collect(graph);
                    assertEquals(1, report.size());
                    assertEquals(error.diagnosticFragment().orElseThrow().begin(), report.getFirst().fragment().orElseThrow().begin());
                    assertEquals(error.diagnosticFragment().orElseThrow().end(), report.getFirst().fragment().orElseThrow().end());
                    final var range = error.diagnosticFragment().orElseThrow();
                    assertEquals(bad, input.substring(range.begin().offset(), range.end().offset()));
                }
            }
        }
    }

    @Test
    void conditionsAndTwoValueDomainDoNotEquateFalseWithZeroOrUnknown() throws Exception {
        final String input = "bool f() { return true; } bool g() { return false; } "
            + "int zero() { return 0; } bool unknown(bool x) { return x; } "
            + "bool choice() { return true ? false : true; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(input);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var yes = CppBooleanLiteralStatementTest.literal(graph, "f", true);
                final var no = CppBooleanLiteralStatementTest.literal(graph, "g", false);
                final var type = CppBooleanLiteralStatementTest.type(graph, yes);
                assertSame(type, CppBooleanLiteralStatementTest.type(graph, no));
                final var zero = assertInstanceOf(IntegerLiteral.class, DirectiveLifecycleChecks.expression(graph, "zero"));
                assertEquals(0, graph.property(zero, Properties.CONSTANT_VALUE).orElseThrow());
                assertTrue(graph.property(zero, Properties.BOOLEAN_CONSTANT_VALUE).isEmpty());
                assertNotSame(type, CppFunctionMacroExpansionStatementTest.only(graph, zero, Relation.HAS_TYPE));
                final var unknown = DirectiveLifecycleChecks.expression(graph, "unknown");
                assertSame(type, CppFunctionMacroExpansionStatementTest.only(graph, unknown, Relation.HAS_TYPE));
                assertTrue(graph.property(unknown, Properties.BOOLEAN_CONSTANT_VALUE).isEmpty());
                assertTrue(graph.property(unknown, Properties.CONSTANT_VALUE).isEmpty());
                final var choice = assertInstanceOf(Conditional.class, DirectiveLifecycleChecks.expression(graph, "choice"));
                assertSame(type, CppFunctionMacroExpansionStatementTest.only(graph, choice, Relation.HAS_TYPE));
                assertTrue(assertInstanceOf(BooleanLiteral.class, choice.condition()).value());
                assertFalse(assertInstanceOf(BooleanLiteral.class, choice.whenTrue()).value());
                assertTrue(assertInstanceOf(BooleanLiteral.class, choice.whenFalse()).value());
                assertTrue(graph.property(choice, Properties.BOOLEAN_CONSTANT_VALUE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }
}
