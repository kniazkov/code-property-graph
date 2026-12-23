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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.4/3", title = "Maximal Munch")
class CppMaximalMunchStatementTest {
    @Test
    void longestPunctuationWinsEvenWhenSubsequentGrammarCannotParseIt() {
        boundaries("x+++y", List.of("x", "++", "+", "y"),
            List.of(CppToken.Kind.IDENTIFIER, CppToken.Kind.INCREMENT, CppToken.Kind.PLUS, CppToken.Kind.IDENTIFIER));
        boundaries("x+++++y", List.of("x", "++", "++", "+", "y"),
            List.of(CppToken.Kind.IDENTIFIER, CppToken.Kind.INCREMENT, CppToken.Kind.INCREMENT,
                CppToken.Kind.PLUS, CppToken.Kind.IDENTIFIER));
        boundaries("x>>=y", List.of("x", ">>=", "y"),
            List.of(CppToken.Kind.IDENTIFIER, CppToken.Kind.RIGHT_SHIFT_ASSIGN, CppToken.Kind.IDENTIFIER));
        boundaries("x>>y", List.of("x", ">>", "y"),
            List.of(CppToken.Kind.IDENTIFIER, CppToken.Kind.RIGHT_SHIFT, CppToken.Kind.IDENTIFIER));
        boundaries("%:%:", List.of("%:%:"), List.of(CppToken.Kind.HASH_HASH));
    }

    @Test
    void ppNumbersConsumeSignsOnlyAfterExponentLettersAndKeepOtherBoundaries() {
        boundaries("1Ex", List.of("1Ex"), List.of(CppToken.Kind.PP_NUMBER));
        boundaries("1e+2", List.of("1e+2"), List.of(CppToken.Kind.FLOATING_LITERAL));
        boundaries("1e+", List.of("1e+"), List.of(CppToken.Kind.PP_NUMBER));
        boundaries("1E-2", List.of("1E-2"), List.of(CppToken.Kind.FLOATING_LITERAL));
        boundaries("1 + 2", List.of("1", "+", "2"),
            List.of(CppToken.Kind.DECIMAL_INTEGER, CppToken.Kind.PLUS, CppToken.Kind.DECIMAL_INTEGER));
        boundaries("1p+2", List.of("1p", "+", "2"),
            List.of(CppToken.Kind.DECIMAL_INTEGER, CppToken.Kind.PLUS, CppToken.Kind.DECIMAL_INTEGER));
        boundaries(".5..e-3", List.of(".5..e-3"), List.of(CppToken.Kind.PP_NUMBER));
        boundaries("1\\\nE+2", List.of("1E+2"), List.of(CppToken.Kind.FLOATING_LITERAL));
        boundaries("1\\u03B1.2", List.of("1\\u03B1.2"), List.of(CppToken.Kind.PP_NUMBER));
        boundaries("1e++2", List.of("1e+", "+", "2"),
            List.of(CppToken.Kind.PP_NUMBER, CppToken.Kind.PLUS, CppToken.Kind.DECIMAL_INTEGER));
    }

    static void boundaries(final String text, final List<String> spellings, final List<CppToken.Kind> kinds) {
        final var source = new StringSource("numbers.cpp", text);
        final var pp = PreprocessingLexer.lex(source);
        final var ordinary = CppLexer.lex(source);
        assertTrue(ordinary.diagnostics().isEmpty(), text);
        assertEquals(spellings.size() + 1, pp.size());
        assertEquals(spellings.size() + 1, ordinary.tokens().size());
        int previousEnd = 0;
        for (int i = 0; i < spellings.size(); i++) {
            final var token = ordinary.tokens().get(i);
            assertEquals(spellings.get(i), pp.get(i).spelling());
            assertEquals(spellings.get(i), token.spelling());
            assertEquals(kinds.get(i), token.kind());
            assertEquals(pp.get(i).fragment(), token.fragment());
            final var range = token.fragment();
            final int begin = range.begin().offset();
            final int end = range.end().offset();
            assertTrue(text.substring(previousEnd, begin).isBlank());
            assertTrue(end > begin);
            previousEnd = end;
            assertEquals(token.spelling(), source.text(range).replace("\\\n", ""));
            final var kind = switch (token.kind()) {
                case DECIMAL_INTEGER, FLOATING_LITERAL, PP_NUMBER -> PreprocessingLexer.Kind.NUMBER;
                case IDENTIFIER -> PreprocessingLexer.Kind.IDENTIFIER;
                default -> PreprocessingLexer.Kind.PUNCTUATOR;
            };
            assertEquals(kind, pp.get(i).kind());
        }
        assertTrue(text.substring(previousEnd).isBlank());
    }

    @Test
    void macroReplacementAndPastePreserveLongestNumberTokenWithoutConversion() {
        final var source = new StringSource("macros.cpp", """
            #define N 1e+2
            #define E 1e+
            #define JOIN(a,b) a##b
            #define Q x+++++y
            #define R x+++y
            N E JOIN(1e,+) JOIN(1,Ex) JOIN(.,5) Q R
            """);
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.reports().isEmpty(), scan.reports().toString());
        assertEquals(7, scan.expansions().size());
        final var expected = List.of(List.of("1e+2"), List.of("1e+"), List.of("1e+"),
            List.of("1Ex"), List.of(".5"), List.of("x", "++", "++", "+", "y"), List.of("x", "++", "+", "y"));
        for (int i = 0; i < expected.size(); i++) {
            final var expansion = scan.expansions().get(i);
            assertEquals(expected.get(i), expansion.tokens().stream().map(CppToken::spelling).toList());
            final var direct = CppLexer.lex(new StringSource(String.join(" ", expected.get(i)))).tokens();
            assertEquals(direct.subList(0, direct.size() - 1).stream().map(CppToken::kind).toList(),
                expansion.tokens().stream().map(CppToken::kind).toList());
            for (final var token : expansion.tokens()) {
                assertEquals(expansion.invocation(), token.fragment());
                assertEquals(List.of("N", "E", "JOIN(1e,+)", "JOIN(1,Ex)", "JOIN(.,5)", "Q", "R").get(i),
                    source.text(token.fragment()));
            }
        }
    }

    @Test
    void exactIssueFixtureStringizesInvalidNumberWithNoConversionAndRetainsProvenance() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lexical/numbers/maximal-example.cpp"));
        assertEquals("#define STR(x) #x\nint f() { log(STR(1Ex)); return 3; }\n", text);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("maximal-example.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var strings = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).toList();
                assertEquals(1, strings.size());
                final var literal = strings.getFirst();
                assertEquals("1Ex", literal.value());
                final var raw = CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.MACRO_ARGUMENT_ORIGIN);
                assertEquals("1Ex", text.substring(raw.fragment().orElseThrow().begin().offset(),
                    raw.fragment().orElseThrow().end().offset()));
                assertEquals("STR(1Ex)", text.substring(literal.fragment().orElseThrow().begin().offset(),
                    literal.fragment().orElseThrow().end().offset()));
                final var returned = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).findFirst().orElseThrow();
                assertEquals(3, returned.value());
                assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class,
                    CppFunctionMacroExpansionStatementTest.only(graph, returned, Relation.HAS_TYPE)).kind());
            }
        }
    }
}
