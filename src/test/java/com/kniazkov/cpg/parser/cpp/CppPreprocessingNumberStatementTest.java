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
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.9/1", title = "Preprocessing Numbers Include Literals")
class CppPreprocessingNumberStatementTest {
    @Test
    void decimalAndFloatingCorpusVectorsAreSinglePpNumbersBeforeConversion() {
        CppMaximalMunchStatementTest.boundaries("123", List.of("123"), List.of(CppToken.Kind.DECIMAL_INTEGER));
        CppMaximalMunchStatementTest.boundaries("1e2L", List.of("1e2L"), List.of(CppToken.Kind.FLOATING_LITERAL));
        for (final String text : List.of("1.5e2", "150.0", ".5", "1.", "1e-2", "1.5f")) {
            CppMaximalMunchStatementTest.boundaries(text, List.of(text), List.of(CppToken.Kind.FLOATING_LITERAL));
        }
    }

    @Test
    void corpusNumberConvertsToExactDecimalLiteralInOrdinaryTokenStream() throws Exception {
        final String text = "#define N 1.5e2\nint direct() { return 1.5e2; }\nint expanded() { return N; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                for (final var name : List.of("direct", "expanded")) {
                    CppFloatingLiteralStatementTest.check(graph, CppFloatingLiteralStatementTest.expression(graph, name),
                        new CppFloatingLiteralStatementTest.Vector("1.5e2", "1.5", 2,
                            com.kniazkov.cpg.tree.FloatingLiteral.Precision.DOUBLE, 15, 1));
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void everyCxx03IntegerBaseAndSuffixBeginsAsOnePpNumberAndConvertsToExactMagnitude() throws Exception {
        CppIntegerLiteralFormsStatementTest.verifyEveryIntegerForm();
    }

    @Test
    void conversionOnlyOccursForRemainingOrdinaryTokensAndRecoversAtWholeBoundary() throws Exception {
        final String text = """
            #define STR(x) #x
            #define BAD 1e+
            #define UNUSED 1Ex
            #define JOIN(a,b) a##b
            const char* raw() { return STR(1e+); }
            int good() { return 123; }
            int badIdentifier() { return 1Ex; }
            int badDirect() { return 1e+; }
            int badMacro() { return BAD; }
            int badPaste() { return JOIN(1e,+); }
            int tail() { return 3; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("conversion.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(java.util.Collections.nCopies(4, "syntax.invalidFloatingLiteral"),
                    diagnostics.stream().map(Diagnostic::code).toList());
                assertTrue(diagnostics.stream().allMatch(d -> d.phase() == Diagnostic.Phase.SYNTAX));
                final var functions = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
                assertEquals(List.of("raw", "good", "badIdentifier", "badDirect", "badMacro", "badPaste", "tail"),
                    functions.stream().map(Function::name).toList());
                for (int i = 0; i < 4; i++) {
                    final var error = assertInstanceOf(ErrorExpression.class,
                        assertInstanceOf(Return.class, functions.get(i + 2).body().statements().getFirst())
                            .expression().orElseThrow());
                    final var diagnostic = diagnostics.get(i);
                    assertEquals(error.code(), diagnostic.code());
                    assertEquals(error.fragment().orElseThrow().begin(), diagnostic.fragment().orElseThrow().begin());
                    assertEquals(error.fragment().orElseThrow().end(), diagnostic.fragment().orElseThrow().end());
                    final var range = error.fragment().orElseThrow();
                    assertEquals(List.of("1Ex", "1e+", "BAD", "JOIN(1e,+)").get(i),
                        text.substring(range.begin().offset(), range.end().offset()));
                    assertTrue(graph.property(error, Properties.CONSTANT_VALUE).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                    if (i >= 2) {
                        final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, error,
                            Relation.HAS_MACRO_EXPANSION);
                        final var emitted = CppFunctionMacroExpansionStatementTest.only(graph, expansion,
                            Relation.HAS_MACRO_TOKEN);
                        assertEquals("1e+", graph.property(emitted, Properties.NAME).orElseThrow());
                    }

                }
                final var good = DirectiveLifecycleChecks.value(graph, "good");
                assertEquals(123, good.value());
                assertEquals(123, graph.property(good, Properties.CONSTANT_VALUE).orElseThrow());
                assertEquals(3, DirectiveLifecycleChecks.value(graph, "tail").value());
                assertEquals("1e+", graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).findFirst().orElseThrow().value());
            }
        }
    }
}
