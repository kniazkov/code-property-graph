/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.6/1", title = "Token Kinds and White Space")
class CppTokenKindsWhitespaceStatementTest {

    @Test
    void corpusTokenClassesAndWordBoundariesAreObservableBeforeGrammar() throws Exception {
        final var text = new StringSource("tokens.cpp", "int value = 1 + 2; return 0; \"a\"");
        final var ordinary = CppLexer.lex(text);
        assertTrue(ordinary.diagnostics().isEmpty());
        assertEquals(List.of(CppToken.Kind.INT, CppToken.Kind.IDENTIFIER, CppToken.Kind.ASSIGN,
            CppToken.Kind.DECIMAL_INTEGER, CppToken.Kind.PLUS, CppToken.Kind.DECIMAL_INTEGER,
            CppToken.Kind.SEMICOLON, CppToken.Kind.RETURN, CppToken.Kind.DECIMAL_INTEGER,
            CppToken.Kind.SEMICOLON, CppToken.Kind.STRING_LITERAL, CppToken.Kind.EOF),
            ordinary.tokens().stream().map(CppToken::kind).toList());
        final var corpus = new StringSource("t_2_6_1_001.cpp", Files.readString(Path.of(
            "specifications/cpp/03/tests/2.6-1/t_2_6_1_001.cpp")));
        final var tokens = PreprocessingLexer.lex(corpus);
        for (final List<String> phrase : List.of(List.of("int", "value"), List.of("1", ";"), List.of("value", "+", "2"), List.of("return", "0"))) {
            assertTrue(java.util.stream.IntStream.rangeClosed(0, tokens.size() - phrase.size()).anyMatch(index ->
                tokens.subList(index, index + phrase.size()).stream().map(PreprocessingLexer.Token::spelling).toList().equals(phrase)));
        }
        // Concatenation may make a valid identifier/pp-number, not necessarily a lexical error.
        final var joined = CppLexer.lex(new StringSource("intvalue return0 1return andvalue"));
        assertTrue(joined.diagnostics().isEmpty());
        assertEquals(List.of("intvalue", "return0", "1return", "andvalue", ""), joined.tokens().stream().map(CppToken::spelling).toList());
        assertEquals(List.of(CppToken.Kind.IDENTIFIER, CppToken.Kind.IDENTIFIER, CppToken.Kind.DECIMAL_INTEGER,
            CppToken.Kind.IDENTIFIER, CppToken.Kind.EOF), joined.tokens().stream().map(CppToken::kind).toList());
        final var alternative = PreprocessingLexer.lex(new StringSource("a/**/and/**/b"));
        assertEquals(List.of("a", "and", "b", ""), alternative.stream().map(PreprocessingLexer.Token::spelling).toList());
        assertTrue(alternative.get(1).separated());
        assertTrue(alternative.get(2).separated());
        assertEquals(PreprocessingLexer.Kind.PUNCTUATOR, alternative.get(1).kind());
        final var separated = CppLexer.lex(new StringSource("a/**/and/**/b"));
        assertEquals(List.of(CppToken.Kind.IDENTIFIER, CppToken.Kind.AND_AND,
            CppToken.Kind.IDENTIFIER, CppToken.Kind.EOF), separated.tokens().stream().map(CppToken::kind).toList());
        assertEquals("and", separated.tokens().get(1).spelling());
        for (final var pair : CppAlternativeTokenCases.PAIRS) {
            if (!Cpp03Words.isAlternativeOperator(pair.alternative())) {
                continue;
            }
            final var split = new StringSource("a /*comment*/ " + pair.alternative() + "\t b");
            final var pp = PreprocessingLexer.lex(split);
            assertTrue(pp.get(1).separated());
            assertTrue(pp.get(2).separated());
            assertEquals(PreprocessingLexer.Kind.PUNCTUATOR, pp.get(1).kind());
            final var tokensAfterPreprocessing = CppLexer.lex(split);
            assertEquals(List.of(CppToken.Kind.IDENTIFIER, pair.kind(), CppToken.Kind.IDENTIFIER, CppToken.Kind.EOF),
                tokensAfterPreprocessing.tokens().stream().map(CppToken::kind).toList());
            assertEquals(pair.alternative(), tokensAfterPreprocessing.tokens().get(1).spelling());
        }
    }

    @Test
    void commentSpacePreventsWordAndOperatorFusionEvenAcrossLogicalSplice() {
        for (final String gap : List.of(" ", "\t", "/**/", "/*multi\nline*/")) {
            final var source = new StringSource("gap.cpp", "int" + gap + "value +"+ gap + "+ 1" + gap + "6");
            final var tokens = CppLexer.lex(source);
            assertEquals(List.of("int", "value", "+", "+", "1", "6", ""), tokens.tokens().stream().map(CppToken::spelling).toList());
            assertTrue(tokens.diagnostics().isEmpty());
            final var phaseThree = PreprocessingLexer.lex(source);
            assertTrue(phaseThree.get(1).separated());
            assertTrue(phaseThree.get(3).separated());
            assertTrue(phaseThree.get(5).separated());
        }
        final var splice = new StringSource("splice.cpp", "int??/\nvalue");
        final var fused = CppLexer.lex(splice).tokens().getFirst();
        assertEquals("intvalue", fused.spelling());
        assertEquals(CppToken.Kind.IDENTIFIER, fused.kind());
        assertEquals(splice.fragment(0, splice.text().length()), fused.fragment());
        final var separated = new StringSource("separated.cpp", "int/??/\n**/value");
        assertEquals(List.of("int", "value", ""), CppLexer.lex(separated).tokens().stream().map(CppToken::spelling).toList());
        assertTrue(PreprocessingLexer.lex(separated).get(1).separated());
    }

    @Test
    void macroReplacementRetainsBoundariesKindsAndPhysicalOrigin() throws Exception {
        final var direct = new StringSource("direct.cpp", "int/**/f() { return 1/**/+2; }");
        final var macro = new StringSource("macro.cpp", "#define TYPE int/**/\n#define OP +/**/\n"
            + "#define F/**/(x)\n#define G(x) x\n#define TWO 1/**/6\nTYPE/**/f() { return 1/**/OP 2; }");
        final var preprocessed = CppPreprocessor.scan(macro);
        assertFalse(preprocessed.macros().get("F").functionLike());
        assertTrue(preprocessed.macros().get("G").functionLike());
        assertEquals(List.of("1", "6"), preprocessed.macros().get("TWO").tokens().stream()
            .map(CppPreprocessor.MacroToken::spelling).toList());
        assertTrue(preprocessed.macros().get("TWO").tokens().get(1).separated());
        final var directTokens = CppLexer.lex(direct).tokens();
        final var expanded = preprocessed.lexRemaining(macro).tokens();
        assertEquals(directTokens.stream().map(CppToken::kind).toList(), expanded.stream().map(CppToken::kind).toList());
        assertEquals(directTokens.stream().map(CppToken::spelling).toList(), expanded.stream().map(CppToken::spelling).toList());
        assertEquals("int", direct.text(directTokens.getFirst().fragment()));
        assertEquals("TYPE", macro.text(expanded.getFirst().fragment()));
        assertEquals("+", direct.text(directTokens.get(7).fragment()));
        assertEquals("OP", macro.text(expanded.get(7).fragment()));
        final var definition = preprocessed.macros().get("OP").tokens().getFirst();
        assertEquals("+", macro.text(definition.range()));
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(macro);
            for (final var snapshot : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var addition = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(snapshot, "f"));
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, addition.left()).value());
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, addition.right()).value());
                assertEquals("+", DirectiveLifecycleChecks.writtenTokens(snapshot, "OP").getFirst());
                assertTrue(DirectiveLifecycleChecks.targets(snapshot, snapshot.root(), Relation.HAS_MACRO_EXPANSION)
                    .stream().anyMatch(node -> DirectiveLifecycleChecks.name(snapshot, node).equals("OP")));
                assertTrue(DiagnosticCollector.collect(snapshot).isEmpty());
            }
        }
    }
}
