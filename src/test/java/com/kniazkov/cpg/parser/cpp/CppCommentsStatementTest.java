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
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.7/1", title = "Comments")
class CppCommentsStatementTest {
    static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/lexical");

    @Test
    void commentExampleRetainsLogicalLineAndArithmeticAcrossPhysicalEndings() throws Exception {
        final String fixture = Files.readString(FIXTURES.resolve("Comments.cpp"));
        for (final String ending : List.of("\n", "\r\n", "\r")) {
            final var source = new StringSource("Comments.cpp", fixture.replace("\n", ending));
            final var phaseThree = PreprocessingLexer.scan(source);
            assertTrue(phaseThree.unterminatedBlockComment().isEmpty());
            assertEquals(List.of("int", "f", "(", ")", "{", "return", "1", "+", "2", ";", "}", ""),
                phaseThree.tokens().stream().map(PreprocessingLexer.Token::spelling).toList());
            final var functionName = phaseThree.tokens().get(1);
            assertTrue(functionName.separated());
            assertEquals(source.fragment(7, 8), functionName.fragment());
            final var returnToken = phaseThree.tokens().get(5);
            assertTrue(returnToken.lineStart());
            assertEquals(1, returnToken.logicalLine());
            assertEquals(new Position(3, 1, source.text().indexOf("return")), returnToken.fragment().begin());
            final var plus = phaseThree.tokens().get(7);
            assertTrue(plus.separated());
            assertEquals("+", source.text(plus.fragment()));
            final var ordinary = CppLexer.lex(source);
            assertTrue(ordinary.diagnostics().isEmpty());
            assertEquals(phaseThree.tokens().stream().map(PreprocessingLexer.Token::spelling).toList(),
                ordinary.tokens().stream().map(CppToken::spelling).toList());
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(source);
                for (final var snapshot : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                    final var unit = assertInstanceOf(TranslationUnit.class, snapshot.root());
                    assertEquals(List.of("f"), unit.functions().stream().map(f -> f.name()).toList());
                    final var addition = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(snapshot, "f"));
                    assertEquals(1, assertInstanceOf(IntegerLiteral.class, addition.left()).value());
                    assertEquals(2, assertInstanceOf(IntegerLiteral.class, addition.right()).value());
                    assertEquals(source.text().indexOf("1/**/"), addition.fragment().orElseThrow().begin().offset());
                    assertEquals(source.text().indexOf("+2") + 2, addition.fragment().orElseThrow().end().offset());
                    assertEquals(CppToken.Kind.PLUS, ordinary.tokens().get(7).kind());
                    assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class,
                        DirectiveLifecycleChecks.targets(snapshot, addition, Relation.HAS_TYPE).getFirst()).kind());
                    assertTrue(DiagnosticCollector.collect(snapshot).isEmpty());
                }
            }
        }
    }

    @Test
    void mutualDelimitersAreInertAndCommentsDoNotNest() throws Exception {
        for (final String ending : List.of("\n", "\r\n", "\r")) {
            final var source = new StringSource("mutual.cpp", "int/* // /* nested */f() { // /* */" + ending
                + "return 7; }");
            final var ordinary = CppLexer.lex(source);
            assertTrue(ordinary.diagnostics().isEmpty());
            assertEquals(List.of("int", "f", "(", ")", "{", "return", "7", ";", "}", ""),
                ordinary.tokens().stream().map(CppToken::spelling).toList());
            final var phaseThree = PreprocessingLexer.scan(source);
            assertTrue(phaseThree.unterminatedBlockComment().isEmpty());
            assertEquals(ordinary.tokens().stream().map(CppToken::spelling).toList(),
                phaseThree.tokens().stream().map(PreprocessingLexer.Token::spelling).toList());
            final var f = phaseThree.tokens().get(1);
            assertTrue(f.separated());
            assertEquals("f", source.text(f.fragment()));
            assertEquals(1, f.fragment().begin().line());
            assertEquals(2, phaseThree.tokens().get(5).fragment().begin().line());
            // Splicing happens before comment recognition; both delimiters can cross it.
            final var split = new StringSource("split.cpp", "int /\\" + ending + "* gap *??/" + ending + "/ f(){return 7;}");
            assertEquals(ordinary.tokens().stream().map(CppToken::spelling).toList(),
                CppLexer.lex(split).tokens().stream().map(CppToken::spelling).toList());
            assertTrue(PreprocessingLexer.lex(split).get(1).separated());
            try (var parser = new Parser(Language.CPP03)) {
                assertEquals(7, DirectiveLifecycleChecks.value(parser.parse(source), "f").value());
                assertEquals(7, DirectiveLifecycleChecks.value(parser.parse(split), "f").value());
            }
        }
        final var corpus = new StringSource("t_2_7_1_001.cpp", Files.readString(Path.of(
            "specifications/cpp/03/tests/2.7-1/t_2_7_1_001.cpp")));
        final var tokens = PreprocessingLexer.lex(corpus);
        assertEquals(0, tokens.stream().filter(item -> item.spelling().equals("\\") || item.spelling().equals("/*")).count());
        assertTrue(tokens.stream().anyMatch(item -> item.spelling().equals("value")));
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(corpus);
            assertEquals("main", ((TranslationUnit) graph.root()).functions().getFirst().name());
            assertTrue(DiagnosticCollector.collect(graph).stream().noneMatch(item -> item.severity() == Diagnostic.Severity.ERROR));
        }
    }

    @Test
    void literalSpellingAndLineCommentControlCharacterPolicyAreSeparate() throws Exception {
        final var literalSource = new StringSource("literal.cpp", "char* f() { return \"/* // */\"; }");
        final var phaseThree = PreprocessingLexer.lex(literalSource);
        final var literal = phaseThree.stream().filter(item -> item.kind() == PreprocessingLexer.Kind.STRING_LITERAL).findFirst().orElseThrow();
        assertEquals("\"/* // */\"", literal.spelling());
        assertEquals(literal.spelling(), literalSource.text(literal.fragment()));
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(literalSource));
            final var string = assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "f"));
            assertEquals("/* // */", string.value());
            assertEquals(literal.fragment().begin(), string.fragment().orElseThrow().begin());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
        for (final String control : List.of("\u000b", "\f")) {
            for (final String suffix : List.of(" \t", " nonwhite */")) {
                final var source = new StringSource("control.cpp", "// comment" + control + suffix + "\nint f(){return 1;}");
                // The nonwhite variant violates the source rule, but no diagnostic is required.
                // CPG's explicit policy consumes the whole line comment without inventing a token.
                final var tokens = PreprocessingLexer.scan(source);
                assertEquals("int", tokens.tokens().getFirst().spelling());
                assertTrue(tokens.forbiddenWhitespace().isEmpty());
                assertTrue(CppLexer.lex(source).diagnostics().isEmpty());
            }
        }
        // Tool input without a physical final newline is recovered at real EOF.
        final var eof = new StringSource("eof.cpp", "int f(){return 1;} // last comment");
        assertTrue(CppLexer.lex(eof).diagnostics().isEmpty());
        assertTrue(PreprocessingLexer.scan(eof).unterminatedBlockComment().isEmpty());
    }

    @Test
    void incompleteBlockCommentIsOnePhysicalPrimaryAndRetainsCompletedSyntax() throws Exception {
        final String complete = "int f() { return 1; }\n";
        final String open = "int f() { return 1; ";
        for (final String ending : List.of("\n", "\r\n", "\r")) {
            for (final String prefix : List.of(complete, open, open + "return ",
                complete + "#define N 1 ", complete + "#if 0\n", complete + "int g(", complete + "class C {")) {
                final String text = prefix.replace("\n", ending) + "/* open??/" + ending;
                final var source = new StringSource("unclosed.cpp", text);
                final var range = source.fragment(text.indexOf("/*"), text.length());
                final var phaseThree = PreprocessingLexer.scan(source);
                assertEquals(range, phaseThree.unterminatedBlockComment().orElseThrow());
                assertEquals(List.of(new CppLexer.Diagnostic(CppLexer.ErrorKind.UNTERMINATED_BLOCK_COMMENT, range)),
                    CppLexer.lex(source).diagnostics());
                final var preprocessing = CppPreprocessor.scan(source);
                assertEquals(1, preprocessing.reports().size(), prefix);
                assertEquals(range, preprocessing.reports().getFirst().diagnostic().fragment().orElseThrow());
                assertEquals(1, preprocessing.lexRemaining(source).diagnostics().size());
                for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).build(),
                    ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
                    ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build())) {
                    try (var parser = new Parser(config)) {
                        final var graph = parser.parse(source);
                        for (final var snapshot : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                            assertOneComment(snapshot, "unclosed.cpp", range.begin(), range.end());
                            final var f = ((TranslationUnit) snapshot.root()).functions().getFirst();
                            assertEquals("f", f.name());
                            assertEquals(1, DirectiveLifecycleChecks.value(snapshot, "f").value());
                        }
                    }
                }
            }
        }
    }

    @Test
    void lowLevelParserWithoutPhysicalReportAndHistoricalJsonAreNotSilentlyChanged() throws Exception {
        final var source = new StringSource("legacy.cpp", "int f() { return 1; } /* open");
        final var failure = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parseRecovering(CppLexer.lex(source)));
        assertEquals(source.fragment(source.text().indexOf("/*"), source.text().length()), failure.fragment());
        final var range = failure.fragment();
        final var error = new com.kniazkov.cpg.tree.ErrorStatement(range, "lexicalError", List.of("UNTERMINATED_BLOCK_COMMENT"));
        final var legacy = new Diagnostic(range, Diagnostic.Phase.SYNTAX, Diagnostic.Severity.ERROR,
            error.code(), error.parameters());
        final var graph = Graph.builder().setRoot(error).addEdge(error, legacy, Relation.HAS_DIAGNOSTIC).create();
        final var restored = DirectiveLifecycleChecks.roundTrip(graph);
        final var reports = DiagnosticCollector.collect(restored);
        assertEquals(1, reports.size());
        assertEquals(Diagnostic.Phase.SYNTAX, reports.getFirst().phase());
        assertEquals("lexicalError", reports.getFirst().code());
        assertEquals(List.of("UNTERMINATED_BLOCK_COMMENT"), reports.getFirst().parameters());
    }

    @Test
    void enteredHeaderEofDoesNotConsumeIncludingSource() throws Exception {
        final var input = new StringSource("main.cpp", "#include \"a.h\"\nint tail() { return 7; }\n");
        final String header = "int earlier(); /* open";
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("a.h", header))).build();
        try (var parser = new Parser(config)) {
            final var graph = parser.parse(input);
            for (final var snapshot : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var unit = (TranslationUnit) snapshot.root();
                assertEquals(List.of("earlier", "tail"), unit.functions().stream().map(f -> f.name()).toList());
                assertEquals(7, DirectiveLifecycleChecks.value(snapshot, "tail").value());
                final var physical = new StringSource("a.h", header).fragment(header.indexOf("/*"), header.length());
                final var report = assertOneComment(snapshot, "a.h", physical.begin(), physical.end());
                assertEquals(1, DirectiveLifecycleChecks.targets(snapshot, report, Relation.FROM_INCLUDE).size());
            }
        }
    }

    static Diagnostic assertOneComment(final Graph graph, final String file, final Position begin, final Position end) {
        final var reports = DiagnosticCollector.collect(graph);
        assertEquals(1, reports.size(), reports.toString());
        final var report = reports.getFirst();
        assertEquals(Diagnostic.Phase.LEXICAL, report.phase());
        assertEquals(Diagnostic.Severity.ERROR, report.severity());
        assertEquals("lexicalError", report.code());
        assertEquals(List.of("UNTERMINATED_BLOCK_COMMENT"), report.parameters());
        assertEquals(file, report.fragment().orElseThrow().source().name());
        assertEquals(begin, report.fragment().orElseThrow().begin());
        assertEquals(end, report.fragment().orElseThrow().end());
        assertEquals(1, graph.nodes().stream().filter(Diagnostic.class::isInstance).count());
        assertEquals(1, graph.incoming(report, Relation.HAS_DIAGNOSTIC).size());
        return report;
    }
}
