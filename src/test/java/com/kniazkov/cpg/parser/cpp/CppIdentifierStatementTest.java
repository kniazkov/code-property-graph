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
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberAccess;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.10/1", title = "Identifiers", missing = {
    "Equivalent UCN macro and parameter names in phase-four lookup/rescan"
})
class CppIdentifierStatementTest {
    @Test
    void exactIssueFixtureAndMacroReplacementResolveSameParameter() throws Exception {
        final String text = Files.readString(CppUcnResearchTest.FIXTURES.resolve("identifier-example.cpp"));
        assertEquals("int f(int \\u00E9) { return \\U000000E9; }\n", text);
        final var direct = new StringSource("direct.cpp", text);
        final var macro = new StringSource("macro.cpp", "#define USE \\U000000e9\n"
            + "int f(int \\u00E9) { return USE; }\n");
        final var directTokens = CppLexer.lex(direct);
        assertTrue(directTokens.diagnostics().isEmpty());
        final var names = directTokens.tokens().stream().filter(token -> token.kind() == CppToken.Kind.IDENTIFIER).toList();
        assertEquals(List.of("f", "\\u00E9", "\\U000000E9"), names.stream().map(CppToken::spelling).toList());
        assertEquals(List.of("f", "é", "é"), names.stream().map(CppToken::nameSpelling).toList());
        assertEquals(6, names.get(1).fragment().end().offset() - names.get(1).fragment().begin().offset());
        assertEquals(10, names.get(2).fragment().end().offset() - names.get(2).fragment().begin().offset());
        final var expansion = CppPreprocessor.scan(macro).expansions().getFirst();
        final var emitted = expansion.tokens().getFirst();
        assertEquals(CppToken.Kind.IDENTIFIER, emitted.kind());
        assertEquals("\\U000000e9", emitted.spelling());
        assertEquals("é", emitted.nameSpelling());
        assertEquals("USE", macro.text(emitted.fragment()));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var source : List.of(direct, macro)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
                    final var parameter = f.parameters().getFirst();
                    assertEquals("é", parameter.name().orElseThrow());
                    final var use = assertInstanceOf(Variable.class,
                        assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
                    assertEquals("é", use.name());
                    assertSame(parameter, only(graph, use, Relation.REFERS_TO));
                    assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class,
                        only(graph, use, Relation.HAS_TYPE)).kind());
                    assertSame(only(graph, parameter, Relation.HAS_TYPE), only(graph, use, Relation.HAS_TYPE));
                    final String spelling = source == direct ? "\\U000000E9" : "USE";
                    final int start = source.text().lastIndexOf(spelling);
                    assertEquals(source.positionAt(start), use.fragment().orElseThrow().begin());
                    assertEquals(source.positionAt(start + spelling.length()), use.fragment().orElseThrow().end());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    if (source == macro) {
                        final var trace = only(graph, use, Relation.HAS_MACRO_EXPANSION);
                        final var token = only(graph, trace, Relation.HAS_MACRO_TOKEN);
                        assertEquals("\\U000000e9", DirectiveLifecycleChecks.name(graph, token));
                        assertEquals("\\U000000e9", DirectiveLifecycleChecks.name(graph,
                            only(graph, token, Relation.MACRO_TOKEN_ORIGIN)));
                    }
                }
            }
        }
    }

    @Test
    void caseAndAllCharactersSignificant() throws Exception {
        final String prefix = "long_" + "x".repeat(4096);
        final List<String> names = List.of("value", "Value", prefix + "a", prefix + "b", "\\u00C9", "\\u00e9");
        final var input = new StringBuilder("int f() { ");
        for (int index = 0; index < names.size(); index++) {
            input.append("int ").append(names.get(index)).append(" = ").append(index + 1).append("; ");
        }
        names.forEach(name -> input.append(name).append("; "));
        input.append("return 0; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("case.cpp", input.toString()));
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var statements = assertInstanceOf(TranslationUnit.class, result.root()).functions()
                    .getFirst().body().statements();
                for (int index = 0; index < names.size(); index++) {
                    final var decl = assertInstanceOf(Declaration.class, statements.get(index)).declarators().getFirst();
                    final var use = assertInstanceOf(Variable.class,
                        assertInstanceOf(ExpressionStatement.class, statements.get(index + names.size())).expression().orElseThrow());
                    assertEquals(CppIdentifier.canonical(names.get(index)), use.name());
                    assertSame(decl, only(result, use, Relation.REFERS_TO));
                }
                assertTrue(DiagnosticCollector.collect(result).isEmpty());
            }
        }
    }

    @Test
    void annexEBoundariesAndInitialPosition() {
        // Historical ranges exclude many modern letters; the exact count is from the frozen table.
        assertEquals(24694, IntStream.rangeClosed(0, 0xFFFF).filter(CppIdentifier::annexE).count());
        for (int point : List.of(0xC0, 0xD6, 0xD8, 0xF6, 0xF8, 0x1F5, 0x384, 0x401,
            0xE50, 0x4E00, 0x9FA5, 0xFFDC)) {
            assertTrue(CppIdentifier.annexE(point), Integer.toHexString(point));
        }
        for (int point : List.of(0xBF, 0xD7, 0xF7, 0x1F6, 0x385, 0x400, 0x9FA6, 0xFFDD, 0x1F600)) {
            assertFalse(CppIdentifier.annexE(point), Integer.toHexString(point));
        }
        final var tokens = CppLexer.lex(new StringSource("1name _name \\u0E50x \\u00C0z"));
        assertEquals(CppToken.Kind.DECIMAL_INTEGER, tokens.tokens().getFirst().kind());
        assertEquals(CppToken.Kind.IDENTIFIER, tokens.tokens().get(1).kind());
        assertEquals(CppToken.Kind.IDENTIFIER, tokens.tokens().get(2).kind());
        assertEquals("๐x", tokens.tokens().get(2).nameSpelling());
        assertEquals("Àz", tokens.tokens().get(3).nameSpelling());
        assertTrue(tokens.diagnostics().isEmpty());
    }

    @Test
    void invalidNamesAreLexicalAndRecoveryPreservesNextStatement() throws Exception {
        for (final String spelling : List.of("\\u00D7", "\\u0041", "\\u00", "\\U0001F600")) {
            final String reason = switch (spelling) {
                case "\\u0041" -> "basicSource";
                case "\\u00" -> "incomplete";
                default -> "identifierRange";
            };
            final var source = new StringSource("invalid.cpp", "\t/*😀*/ int f() { int " + spelling + "; return 2; }\n");
            final var lexical = CppLexer.lex(source);
            final var report = lexical.diagnostics().getFirst();
            assertEquals(CppLexer.ErrorKind.INVALID_IDENTIFIER, report.kind());
            assertEquals(List.of(spelling, reason), report.parameters());
            final int begin = source.text().indexOf(spelling);
            final var range = source.fragment(begin, begin + spelling.length());
            assertEquals(range, report.fragment());
            assertEquals(CppToken.Kind.INVALID_IDENTIFIER, lexical.tokens().stream()
                .filter(token -> token.spelling().equals(spelling)).findFirst().orElseThrow().kind());
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(source);
                for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                    final var reports = DiagnosticCollector.collect(result);
                    assertEquals(1, reports.size());
                    final var diagnostic = reports.getFirst();
                    assertEquals(Diagnostic.Phase.LEXICAL, diagnostic.phase());
                    assertEquals("lexical.invalidIdentifier", diagnostic.code());
                    assertEquals(List.of(spelling, reason), diagnostic.parameters());
                    assertEquals(range.begin(), diagnostic.fragment().orElseThrow().begin());
                    assertEquals(range.end(), diagnostic.fragment().orElseThrow().end());
                    final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                    assertEquals(2, assertInstanceOf(IntegerLiteral.class,
                        assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow()).value());
                }
            }
        }
    }

    @Test
    void canonicalClassTypeAndMemberNamesAreUsedByAnalysis() throws Exception {
        final var source = new StringSource("class.cpp",
            "class \\u00C9 { public: int \\u00E9; }; int f(\\U000000C9 p) { return p.\\U000000E9; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var unit = assertInstanceOf(TranslationUnit.class, result.root());
                final var clazz = unit.classes().getFirst();
                assertEquals("É", clazz.name());
                final var field = assertInstanceOf(Declaration.class, clazz.members().getLast()).declarators().getFirst();
                assertEquals("é", field.name());
                final var f = unit.functions().getFirst();
                final var parameter = f.parameters().getFirst();
                assertEquals("É", parameter.typeName());
                assertEquals("\\U000000C9", parameter.typeSpelling());
                final var type = only(result, parameter, Relation.HAS_TYPE);
                assertSame(clazz, only(result, type, Relation.TYPE_DECLARATION));
                final var use = assertInstanceOf(MemberAccess.class,
                    assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
                assertEquals("é", use.name());
                // Field binding is a later analysis task even for ASCII member names.
                // The receiver and class type remain bound, and both member names are canonical.
                assertTrue(DirectiveLifecycleChecks.targets(result, use, Relation.REFERS_TO).isEmpty());
                assertSame(parameter, only(result, use.receiver(), Relation.REFERS_TO));
                assertTrue(DiagnosticCollector.collect(result).isEmpty());
            }
        }
    }

    @Test
    void invalidGeneratedNameRetainsInvocationAndOriginalSpelling() throws Exception {
        final var source = new StringSource("bad-macro.cpp",
            "#define BAD \\u00D7\nint f() { BAD; return 2; }\n");
        final var expansion = CppPreprocessor.scan(source).expansions().getFirst();
        assertEquals(CppToken.Kind.INVALID_IDENTIFIER, expansion.tokens().getFirst().kind());
        assertEquals("\\u00D7", expansion.tokens().getFirst().spelling());
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var finding = DiagnosticCollector.findings(result).getFirst();
                final var report = finding.diagnostic();
                assertEquals(Diagnostic.Phase.LEXICAL, report.phase());
                assertEquals("lexical.invalidIdentifier", report.code());
                assertEquals(List.of("\\u00D7", "identifierRange"), report.parameters());
                final int start = source.text().lastIndexOf("BAD");
                assertEquals(source.positionAt(start), report.fragment().orElseThrow().begin());
                assertEquals(source.positionAt(start + 3), report.fragment().orElseThrow().end());
                assertEquals(1, DiagnosticCollector.collect(result).size());
                final var trace = only(result, finding.anchors().getFirst(), Relation.HAS_MACRO_EXPANSION);
                final var token = only(result, trace, Relation.HAS_MACRO_TOKEN);
                assertEquals("\\u00D7", DirectiveLifecycleChecks.name(result, token));
                assertEquals("\\u00D7", DirectiveLifecycleChecks.name(result,
                    only(result, token, Relation.MACRO_TOKEN_ORIGIN)));
                final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                assertEquals(2, assertInstanceOf(IntegerLiteral.class,
                    assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow()).value());
            }
        }
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var targets = DirectiveLifecycleChecks.targets(graph, node, relation);
        assertEquals(1, targets.size(), relation.name());
        return targets.getFirst();
    }
}
