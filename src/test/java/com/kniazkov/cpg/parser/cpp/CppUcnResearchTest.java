/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Research regression only; the complete 2.2/2 statement group belongs to #320. */
class CppUcnResearchTest {

    static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/lexical/ucn");
    private static final List<String> VALUES = List.of("00E9", "0041", "001F", "007F");

    @Test
    void directAndMacroTokensKeepWrittenUniversalNameBeforeTheDecoderChecksIt() throws Exception {
        for (final String value : VALUES) {
            final var direct = input(value, "direct");
            final var macro = input(value, "macro");
            final String spelling = "\"\\u" + value + "\"";
            final var written = PreprocessingLexer.lex(direct).stream()
                .filter(item -> item.kind() == PreprocessingLexer.Kind.STRING_LITERAL).findFirst().orElseThrow();
            assertEquals(spelling, written.spelling());
            assertEquals(spelling, direct.text(written.fragment()));
            assertEquals(1, written.fragment().begin().line());
            assertEquals(11, written.fragment().begin().column());
            assertEquals(8, written.fragment().end().offset() - written.fragment().begin().offset());
            final var tokens = CppLexer.lex(direct);
            assertTrue(tokens.diagnostics().isEmpty());
            final var plain = tokens.tokens().stream().filter(item -> item.kind() == CppToken.Kind.STRING_LITERAL)
                .findFirst().orElseThrow();
            assertEquals(spelling, plain.spelling());
            assertEquals(written.fragment(), plain.fragment());

            final var preprocessed = CppPreprocessor.scan(macro);
            assertTrue(preprocessed.reports().isEmpty());
            final var replacement = preprocessed.macros().get("VALUE").tokens().getFirst();
            assertEquals(spelling, replacement.spelling());
            assertEquals(spelling, macro.text(replacement.range()));
            assertEquals(1, replacement.range().begin().line());
            final var expansion = preprocessed.expansions().getFirst();
            final var emitted = expansion.tokens().getFirst();
            assertEquals(plain.kind(), emitted.kind());
            assertEquals(plain.spelling(), emitted.spelling());
            assertEquals("VALUE", macro.text(emitted.fragment()));
            assertEquals(2, emitted.fragment().begin().line());
            assertEquals(11, emitted.fragment().begin().column());
            assertEquals(5, emitted.fragment().end().offset() - emitted.fragment().begin().offset());
        }
    }

    @Test
    void strictCurrentCpp03ProjectPolicyKeepsRecoveryAndMacroOriginInGraphJson() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final String value : VALUES) {
                for (final String form : List.of("direct", "macro")) {
                    final var source = input(value, form);
                    final boolean macro = form.equals("macro");
                    final int begin = macro ? source.text().lastIndexOf("VALUE") : source.text().indexOf('"') + (value.equals("00E9") ? 0 : 1);
                    final int end = begin + (macro ? 5 : value.equals("00E9") ? 8 : 6);
                    final var original = parser.parse(source);
                    for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                        final var f = unit.functions().getFirst();
                        final var expression = assertInstanceOf(ExpressionStatement.class,
                            f.body().statements().getFirst()).expression().orElseThrow();
                        assertEquals(source.fragment(begin, end).begin(), expression.fragment().orElseThrow().begin());
                        assertEquals(source.fragment(begin, end).end(), expression.fragment().orElseThrow().end());
                        assertEquals(source.name(), expression.fragment().orElseThrow().source().name());
                        if (value.equals("00E9")) {
                            final var string = assertInstanceOf(StringLiteral.class, expression);
                            assertEquals("é", string.value());
                            assertEquals(List.of(0x00E9), string.value().codePoints().boxed().toList());
                            assertFalse(string.wide());
                            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                        } else {
                            final var error = assertInstanceOf(ErrorExpression.class, expression);
                            assertEquals("syntax.invalidStringLiteral", error.code());
                            assertEquals(List.of("\\u" + value, value.equals("0041") ? "basicSource" : "control"), error.parameters());
                            final var findings = DiagnosticCollector.findings(graph);
                            assertEquals(1, findings.size());
                            final var report = findings.getFirst().diagnostic();
                            assertEquals(Diagnostic.Phase.SYNTAX, report.phase());
                            assertEquals(Diagnostic.Severity.ERROR, report.severity());
                            assertEquals("syntax.invalidStringLiteral", report.code());
                            assertEquals(error.parameters(), report.parameters());
                            assertEquals(expression.fragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
                            assertEquals(expression.fragment().orElseThrow().end(), report.fragment().orElseThrow().end());
                            assertEquals(List.of(expression), findings.getFirst().anchors());
                            assertSame(report, only(graph, expression, Relation.HAS_DIAGNOSTIC));
                        }
                        // Valid ordinary UCN text now has a target array; malformed UCNs never do.
                        if (expression instanceof StringLiteral string) {
                            CppStringArrayTest.array(graph, string, ComputedType.Kind.CHAR, 2);
                            assertEquals(List.of(java.math.BigInteger.valueOf(233), java.math.BigInteger.ZERO),
                                string.executionCodes().orElseThrow());
                        } else {
                            assertTrue(DirectiveLifecycleChecks.targets(graph, expression, Relation.HAS_TYPE).isEmpty());
                        }
                        // Independent supported integer syntax and analysis remain available.
                        final var result = assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow();
                        assertEquals(0, assertInstanceOf(IntegerLiteral.class, result).value());
                        assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class,
                            only(graph, result, Relation.HAS_TYPE)).kind());
                        if (macro) {
                            final var expansion = only(graph, expression, Relation.HAS_MACRO_EXPANSION);
                            assertEquals("VALUE", DirectiveLifecycleChecks.name(graph, expansion));
                            final var token = only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                            final String spelling = "\"\\u" + value + "\"";
                            assertEquals(spelling, DirectiveLifecycleChecks.name(graph, token));
                            final var origin = only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                            assertEquals(spelling, DirectiveLifecycleChecks.name(graph, origin));
                            assertEquals(source.fragment(source.text().indexOf('"'), source.text().indexOf('"') + 8).begin(),
                                origin.fragment().orElseThrow().begin());
                            assertEquals(1, origin.fragment().orElseThrow().begin().line());
                            assertEquals(8, origin.fragment().orElseThrow().end().offset() - origin.fragment().orElseThrow().begin().offset());
                        } else {
                            assertTrue(DirectiveLifecycleChecks.targets(graph, expression, Relation.HAS_MACRO_EXPANSION).isEmpty());
                        }
                    }
                }
            }
        }
    }

    private static StringSource input(final String value, final String form) throws Exception {
        final String file = "U" + value + "-" + form + ".cpp";
        return new StringSource(file, Files.readString(FIXTURES.resolve(file)));
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var matches = DirectiveLifecycleChecks.targets(graph, node, relation);
        assertEquals(1, matches.size(), relation.name());
        return matches.getFirst();
    }
}
