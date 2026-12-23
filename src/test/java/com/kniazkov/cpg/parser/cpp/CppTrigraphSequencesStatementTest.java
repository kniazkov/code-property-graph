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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.3/1", title = "Trigraph Sequences")
class CppTrigraphSequencesStatementTest {

    static final Path FIXTURE = Path.of("src/test/resources/fixtures/cpp/03/lexical/Trigraph.cpp");
    private static final String ENDS = "=/'()!<>-";
    private static final String REPLACEMENTS = "#\\^[]|{}~";

    @Test
    void allNinePhysicalSpellingsAndMacroTokensMatchDirectCharacterKinds() {
        assertEquals(9, ENDS.length());
        assertEquals(9, REPLACEMENTS.length());
        for (int index = 0; index < ENDS.length(); index++) {
            final String written = "??" + ENDS.charAt(index);
            final String direct = Character.toString(REPLACEMENTS.charAt(index));
            final var source = new StringSource("trigraph.cpp", written);
            final var logical = new SplicedSource(source).nextLine().orElseThrow();
            assertEquals(direct, logical.text(), written);
            assertEquals(1, logical.units().size());
            assertEquals(source.fragment(0, 3), logical.units().getFirst());
            assertEquals(written, source.text(logical.units().getFirst()));
            final var plain = new StringSource("plain.cpp", direct);
            final var phaseThree = PreprocessingLexer.lex(source).getFirst();
            assertEquals(PreprocessingLexer.lex(plain).getFirst().kind(), phaseThree.kind());
            assertEquals(direct, phaseThree.spelling());
            assertEquals(source.fragment(0, 3), phaseThree.fragment());
            final var ordinary = CppLexer.lex(source);
            final var directToken = CppLexer.lex(plain).tokens().getFirst();
            assertEquals(directToken.kind(), ordinary.tokens().getFirst().kind(), written);
            assertEquals(direct, ordinary.tokens().getFirst().spelling());
            assertEquals(source.fragment(0, 3), ordinary.tokens().getFirst().fragment());
            // A standalone backslash is a preprocessing OTHER token, not ordinary C++ punctuation.
            assertEquals(direct.equals("\\") ? PreprocessingLexer.Kind.OTHER : PreprocessingLexer.Kind.PUNCTUATOR,
                phaseThree.kind());
            assertEquals(direct.equals("\\") ? 1 : 0, ordinary.diagnostics().size());
            final var macro = new StringSource("macro.cpp", "#define M " + written + " \nM\n");
            final var scan = CppPreprocessor.scan(macro);
            assertTrue(scan.reports().isEmpty(), written);
            final var replacement = scan.macros().get("M").tokens().getFirst();
            assertEquals(direct, replacement.spelling());
            assertEquals(macro.fragment(10, 13), replacement.range());
            final var expansion = scan.expansions().getFirst();
            final var emitted = expansion.tokens().getFirst();
            assertEquals(directToken.kind(), emitted.kind(), written);
            assertEquals(direct, emitted.spelling());
            final int use = macro.text().lastIndexOf("M");
            assertEquals(macro.fragment(use, use + 1), emitted.fragment());
            assertEquals(macro.fragment(use, use + 1), expansion.invocation());
            assertEquals("M", macro.text(emitted.fragment()));
        }
    }

    @Test
    void exampleSkipsPhysicalSpliceButRetainsDefinitionDigitsAndInvocation() throws Exception {
        final String fixture = Files.readString(FIXTURE);
        for (final String ending : List.of("\n", "\r\n", "\r")) {
            final var source = new StringSource("Trigraph.cpp", fixture.replace("\n", ending));
            final var lines = new SplicedSource(source);
            final var first = lines.nextLine().orElseThrow();
            assertEquals("#define N 16", first.text());
            assertEquals("??=", source.text(first.units().getFirst()));
            final var six = first.units().getLast();
            assertEquals("6", source.text(six));
            assertEquals(2, six.begin().line());
            assertEquals(1, six.begin().column());
            assertEquals(2, six.end().column());
            final var second = lines.nextLine().orElseThrow();
            assertEquals("int f() { return N; }", second.text());
            for (final char bracket : List.of('{', '}')) {
                final var unit = second.units().get(second.text().indexOf(bracket));
                assertEquals(3, unit.end().offset() - unit.begin().offset());
                assertEquals(bracket == '{' ? "??<" : "??>", source.text(unit));
            }
            assertTrue(lines.nextLine().isEmpty());
            final var preprocessed = CppPreprocessor.scan(source);
            final var direct = new StringSource("Direct.cpp", "int f() ??< return 1??/" + ending + "6; ??>");
            final var directToken = CppLexer.lex(direct).tokens().stream()
                .filter(token -> token.spelling().equals("16")).findFirst().orElseThrow();
            final var finalTokens = preprocessed.lexRemaining(source);
            final var expanded = finalTokens.tokens().stream().filter(token -> token.spelling().equals("16")).findFirst().orElseThrow();
            assertEquals(CppToken.Kind.DECIMAL_INTEGER, directToken.kind());
            assertEquals(directToken.kind(), expanded.kind());
            assertEquals(directToken.spelling(), expanded.spelling());
            assertEquals("1??/" + ending + "6", direct.text(directToken.fragment()));
            assertEquals("N", source.text(expanded.fragment()));
            assertTrue(finalTokens.diagnostics().isEmpty());
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(source);
                for (final var snapshot : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                    final var literal = DirectiveLifecycleChecks.value(snapshot, "f");
                    assertEquals(16, literal.value());
                    assertEquals(expanded.fragment().begin(), literal.fragment().orElseThrow().begin());
                    assertEquals(expanded.fragment().end(), literal.fragment().orElseThrow().end());
                    assertEquals(3, literal.fragment().orElseThrow().begin().line());
                    final var type = only(snapshot, literal, Relation.HAS_TYPE);
                    assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class, type).kind());
                    final var body = assertInstanceOf(TranslationUnit.class, snapshot.root()).functions().getFirst().body();
                    final var range = body.fragment().orElseThrow();
                    assertEquals(source.text().indexOf("??<"), range.begin().offset());
                    assertEquals(source.text().indexOf("??>") + 3, range.end().offset());
                    final var expansion = DirectiveLifecycleChecks.assertBinding(snapshot, "f", "N", 3, 1);
                    final var token = only(snapshot, expansion, Relation.HAS_MACRO_TOKEN);
                    assertEquals("16", DirectiveLifecycleChecks.name(snapshot, token));
                    final var origin = only(snapshot, token, Relation.MACRO_TOKEN_ORIGIN);
                    assertEquals("16", DirectiveLifecycleChecks.name(snapshot, origin));
                    final Fragment physical = origin.fragment().orElseThrow();
                    assertEquals(1, physical.begin().line());
                    assertEquals(2, physical.end().line());
                    assertEquals(six.end(), physical.end());
                    assertEquals(source.text().indexOf("1??/"), physical.begin().offset());
                    assertTrue(DiagnosticCollector.collect(snapshot).isEmpty());
                }
                assertEquals(16, DirectiveLifecycleChecks.value(parser.parse(direct), "f").value());
            }
        }
    }

    @Test
    void corpusVectorAndOrderBeforeCommentsAreObservable() throws Exception {
        final var corpus = new StringSource("t_2_3_1_001.cpp", Files.readString(Path.of(
            "specifications/cpp/03/tests/2.3-1/t_2_3_1_001.cpp")));
        final var phaseThree = PreprocessingLexer.lex(corpus);
        assertEquals("#", phaseThree.getFirst().spelling());
        assertEquals("??=", corpus.text(phaseThree.getFirst().fragment()));
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(corpus);
            final var conditional = assertInstanceOf(com.kniazkov.cpg.tree.Conditional.class,
                DirectiveLifecycleChecks.expression(graph, "main"));
            final var comparison = assertInstanceOf(com.kniazkov.cpg.tree.EqualTo.class, conditional.condition());
            assertEquals(3, assertInstanceOf(com.kniazkov.cpg.tree.IntegerLiteral.class, comparison.left()).value());
            assertEquals(3, assertInstanceOf(com.kniazkov.cpg.tree.IntegerLiteral.class, comparison.right()).value());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
        for (final String ending : List.of("\n", "\r\n", "\r")) {
            final var source = new StringSource("comments.cpp", "// ignored??/" + ending
                + "??=define NOT_A_DIRECTIVE 1" + ending + "/* ???= а😀b */ int f() ??< return 7; ??>");
            final var tokens = PreprocessingLexer.lex(source);
            assertEquals("int", tokens.getFirst().spelling());
            assertEquals(3, tokens.getFirst().fragment().begin().line());
            assertTrue(tokens.getFirst().lineStart());
            assertTrue(CppPreprocessor.scan(source).occurrences().isEmpty());
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(source);
                assertEquals(7, DirectiveLifecycleChecks.value(graph, "f").value());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var matches = DirectiveLifecycleChecks.targets(graph, node, relation);
        assertEquals(1, matches.size());
        return matches.getFirst();
    }
}
