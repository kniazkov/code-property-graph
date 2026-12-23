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
import com.kniazkov.cpg.parser.TranslationUnitOptions.MacroOperation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.LogicalOr;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.11/2", title = "Reserved Alternative Representations",
    missing = {
        "Ordinary-expression nodes and results for ! and ~ (task #526)",
        "Ordinary-expression nodes and results for &, |, ^ and != (task #527)",
        "Ordinary-expression nodes, type and assignment effects for &=, |= and ^= (after task #445)"
    })
class CppReservedAlternativeStatementTest {
    private static final List<String> WORDS = List.of(
        "and", "and_eq", "bitand", "bitor", "compl", "not", "not_eq", "or", "or_eq", "xor", "xor_eq");

    private static final List<CppToken.Kind> PRIMARY = List.of(
        CppToken.Kind.AND_AND, CppToken.Kind.AMPERSAND_ASSIGN, CppToken.Kind.AMPERSAND,
        CppToken.Kind.PIPE, CppToken.Kind.TILDE, CppToken.Kind.NOT, CppToken.Kind.NOT_EQUAL,
        CppToken.Kind.OR_OR, CppToken.Kind.PIPE_ASSIGN, CppToken.Kind.CARET, CppToken.Kind.CARET_ASSIGN);

    @Test
    void allAlphabeticAlternativeRepresentationsAreReservedBeforeMacroLookup() {
        final var source = new StringSource("operators.cpp", String.join(" ", WORDS));
        final var pp = PreprocessingLexer.lex(source);
        final var ordinary = CppLexer.lex(source);
        assertTrue(ordinary.diagnostics().isEmpty());
        for (int index = 0; index < WORDS.size(); index++) {
            final String word = WORDS.get(index);
            assertEquals(PreprocessingLexer.Kind.PUNCTUATOR, pp.get(index).kind());
            final var token = ordinary.tokens().get(index);
            assertEquals(PRIMARY.get(index), token.kind());
            assertEquals(word, token.spelling());
            assertEquals(pp.get(index).fragment(), token.fragment());
            assertEquals(word, source.text(token.fragment()));
            assertThrows(IllegalArgumentException.class, () -> MacroOperation.define(word + "=7"));
            assertThrows(IllegalArgumentException.class, () -> MacroOperation.undefine(word));
        }
        final var generated = new StringBuilder();
        for (int index = 0; index < WORDS.size(); index++) {
            generated.append("#define K").append(index).append(' ').append(WORDS.get(index)).append('\n');
        }
        for (int index = 0; index < WORDS.size(); index++) {
            generated.append("K").append(index).append(' ');
        }
        generated.append('\n');
        final var generatedSource = new StringSource("generated-operators.cpp", generated.toString());
        final var scan = CppPreprocessor.scan(generatedSource);
        assertTrue(scan.reports().isEmpty());
        assertEquals(WORDS.size(), scan.expansions().size());
        for (int index = 0; index < WORDS.size(); index++) {
            final var expansion = scan.expansions().get(index);
            final var token = expansion.tokens().getFirst();
            assertEquals(ordinary.tokens().get(index).kind(), token.kind());
            assertEquals(WORDS.get(index), token.spelling());
            assertEquals("K" + index, generatedSource.text(token.fragment()));
            assertFalse(expansion.emissions().getFirst().identifier());
        }
    }

    @Test
    void alternativeOperatorInDirectiveIsNotAnOrdinaryMacroName() throws Exception {
        final var source = new StringSource("directive.cpp",
            "#define and 7\n#ifdef or\nint bad() { return 0; }\n#endif\n"
            + "#if defined(xor)\nint bad2() { return 0; }\n#endif\n"
            + "#define OP and\n#if 1 OP not 0\nint good() { return 3; }\n#endif\n");
        final var scan = CppPreprocessor.scan(source);
        assertFalse(scan.macros().containsKey("and"));
        assertEquals(List.of("preprocessing.invalidMacroDirective", "preprocessing.invalidCondition",
            "preprocessing.invalidCondition"), scan.reports().stream().map(report -> report.diagnostic().code()).toList());
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                assertEquals(3, DiagnosticCollector.collect(result).size());
                final var functions = assertInstanceOf(TranslationUnit.class, result.root()).functions();
                assertEquals(List.of("good"), functions.stream().map(function -> function.name()).toList());
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                    functions.getFirst().body().statements().getFirst()).expression().orElseThrow()).value());
            }
        }
    }

    @Test
    void exactIssueExampleAndMacroGeneratedReservedWordRecoverAtTheName() throws Exception {
        final String fixture = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lexical/keywords/reserved-example.cpp"));
        assertEquals("int f() { int and; return 3; }\n", fixture);
        final var direct = new StringSource("direct.cpp", fixture);
        final var macro = new StringSource("macro.cpp", "#define WORD and\nint f() { int WORD; return 3; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            for (final var source : List.of(direct, macro)) {
                final var graph = parser.parse(source);
                for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                    final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                    final var error = assertInstanceOf(ErrorStatement.class, f.body().statements().getFirst());
                    assertEquals("syntax.reservedIdentifier", error.code());
                    assertEquals(List.of("and"), error.parameters());
                    final var report = DiagnosticCollector.collect(result).getFirst();
                    assertEquals(Diagnostic.Phase.SYNTAX, report.phase());
                    assertEquals(1, DiagnosticCollector.collect(result).size());
                    final String written = source == direct ? "and" : "WORD";
                    final int offset = source.text().indexOf(written + ";");
                    assertEquals(source.positionAt(offset), report.fragment().orElseThrow().begin());
                    assertEquals(source.positionAt(offset + written.length()), report.fragment().orElseThrow().end());
                    assertEquals(3, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                        f.body().statements().getLast()).expression().orElseThrow()).value());
                    if (source == macro) {
                        final var expansion = DirectiveLifecycleChecks.targets(result, error, Relation.HAS_MACRO_EXPANSION).getFirst();
                        final var token = DirectiveLifecycleChecks.targets(result, expansion, Relation.HAS_MACRO_TOKEN).getFirst();
                        assertEquals("and", DirectiveLifecycleChecks.name(result, token));
                    }
                }
            }
            final var good = parser.parse(new StringSource("int f() { int value; return 3; }\n"));
            assertTrue(DiagnosticCollector.collect(good).isEmpty());
        }
    }

    @Test
    void generatedWordOperatorKeepsOriginalTokenSpellingWithPrimaryKind() {
        final var source = new StringSource("formed.cpp",
            "#define JOIN(a,b) a##b\n#define STR(x) #x\nJOIN(an,d) STR(and)\n");
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.reports().isEmpty());
        assertEquals(CppToken.Kind.AND_AND, scan.expansions().getFirst().tokens().getFirst().kind());
        assertEquals("and", scan.expansions().getFirst().tokens().getFirst().spelling());
        assertEquals("\"and\"", scan.expansions().getLast().tokens().getFirst().spelling());
    }

    @Test
    void supportedAlternativeWordsAndPrimaryOperatorsAlreadyProduceEquivalentNodes() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final String spelling : List.of("and", "&&", "or", "||")) {
                final var source = new StringSource("word.cpp",
                    "int f(int x) { return x " + spelling + " x; }\n");
                final var graph = parser.parse(source);
                for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                    final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                    final var value = assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow();
                    if (spelling.equals("and") || spelling.equals("&&")) {
                        assertInstanceOf(LogicalAnd.class, value);
                    } else {
                        assertInstanceOf(LogicalOr.class, value);
                    }
                    final var type = DirectiveLifecycleChecks.targets(result, value, Relation.HAS_TYPE).getFirst();
                    assertEquals(ComputedType.Kind.BOOL, assertInstanceOf(ComputedType.class, type).kind());
                    assertTrue(DiagnosticCollector.collect(result).isEmpty());
                }
            }
        }
    }
}
