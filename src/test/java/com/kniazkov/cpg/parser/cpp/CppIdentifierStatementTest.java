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
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.parser.TranslationUnitOptions.MacroOperation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberAccess;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.10/1", title = "Identifiers")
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
                assertEquals("É", parameter.normalizedType());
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

    @Test
    void exactMacroKeyFixtureAndRawParameterSubstitution() throws Exception {
        final String text = Files.readString(CppUcnResearchTest.FIXTURES.resolve("macro-key-example.cpp"));
        assertEquals("#define \\u00E9 7\n#define F(\\u00E9) #\\U000000E9\n"
            + "int n = \\U000000E9;\nconst char *s = F(abc);\n", text);
        final var scanned = CppPreprocessor.scan(new StringSource("example.cpp", text));
        assertTrue(scanned.reports().isEmpty());
        assertEquals("\\u00E9", scanned.macros().get("é").name());
        assertEquals("\\u00E9", scanned.macros().get("F").parameters().getFirst().spelling());
        assertEquals(List.of("7", "\"abc\""), scanned.expansions().stream()
            .map(expansion -> expansion.tokens().getFirst().spelling()).toList());

        final var source = new StringSource("expanded.cpp",
            "#define \\u00E9 7\n#define \\u00C9 8\n#define F(\\u00E9) #\\U000000E9\n"
            + "#define ID(\\u00E9) \\U000000e9\n#define CAT(\\u00E9) p ## \\U000000E9\n"
            + "#define FN F\n#define WRAP F(abc)\n#define WRAPCAT CAT(\\u00C9)\n"
            + "int f() { F(\\U000000E9); FN(abc); CAT(\\u00C9); WRAP; WRAPCAT; return ID(\\U000000E9); }\n");
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.reports().isEmpty());
        assertEquals(List.of("\"\\U000000E9\"", "\"abc\"", "p\\u00C9", "\"abc\"", "p\\u00C9", "7"), scan.expansions().stream()
            .map(expansion -> expansion.tokens().getFirst().spelling()).toList());
        assertEquals("pÉ", scan.expansions().get(2).tokens().getFirst().nameSpelling());
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                final var statements = f.body().statements();
                final var first = assertInstanceOf(StringLiteral.class,
                    assertInstanceOf(ExpressionStatement.class, statements.get(0)).expression().orElseThrow());
                assertEquals("é", first.value());
                final var trace = only(result, first, Relation.HAS_MACRO_EXPANSION);
                final var token = only(result, trace, Relation.HAS_MACRO_TOKEN);
                assertEquals("\"\\U000000E9\"", DirectiveLifecycleChecks.name(result, token));
                final int start = source.text().indexOf("F(\\U000000E9)");
                assertEquals(source.positionAt(start), first.fragment().orElseThrow().begin());
                assertEquals(source.positionAt(start + "F(\\U000000E9)".length()), first.fragment().orElseThrow().end());
                assertEquals("abc", assertInstanceOf(StringLiteral.class,
                    assertInstanceOf(ExpressionStatement.class, statements.get(1)).expression().orElseThrow()).value());
                assertEquals("pÉ", assertInstanceOf(Variable.class,
                    assertInstanceOf(ExpressionStatement.class, statements.get(2)).expression().orElseThrow()).name());
                assertEquals("abc", assertInstanceOf(StringLiteral.class,
                    assertInstanceOf(ExpressionStatement.class, statements.get(3)).expression().orElseThrow()).value());
                assertEquals("pÉ", assertInstanceOf(Variable.class,
                    assertInstanceOf(ExpressionStatement.class, statements.get(4)).expression().orElseThrow()).name());
                assertEquals(7, assertInstanceOf(IntegerLiteral.class,
                    assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow()).value());
            }
        }
    }

    @Test
    void macroKeyDirectiveMembershipRedefinitionAndConfiguredOperations() throws Exception {
        final var source = new StringSource("directive.cpp",
            "#define \\u00E9 7\n#define \\U000000e9 7\n#define \\u00C9 8\n"
            + "#ifdef \\U000000E9\nint f() { return \\u00e9; }\n#endif\n"
            + "#if defined(\\u00E9) && \\U000000C9 == 8\nint g() { return \\U000000C9; }\n#endif\n"
            + "#undef \\U000000e9\n#ifndef \\u00E9\nint h() { return 9; }\n#endif\n");
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.reports().isEmpty());
        assertFalse(scan.macros().containsKey("é"));
        assertEquals("\\u00C9", scan.macros().get("É").name());
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var functions = assertInstanceOf(TranslationUnit.class, result.root()).functions();
                assertEquals(List.of("f", "g", "h"), functions.stream().map(function -> function.name()).toList());
                for (int index = 0; index < functions.size(); index++) {
                    assertEquals(7 + index, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                        functions.get(index).body().statements().getFirst()).expression().orElseThrow()).value());
                }
                assertTrue(DiagnosticCollector.collect(result).isEmpty());
            }
            final var configured = new StringSource("configured.cpp",
                "#ifdef \\U000000E9\nint f() { return \\U000000e9; }\n#endif\n"
                + "#ifndef \\u00C9\nint g() { return 2; }\n#endif\n");
            final var options = new TranslationUnitOptions(Path.of(""), List.of(), List.of(
                MacroOperation.define("\\u00E9=7"), MacroOperation.define("\\u00C9=8"),
                MacroOperation.undefine("\\U000000C9")));
            final var result = parser.parse(configured, options);
            final var functions = assertInstanceOf(TranslationUnit.class, result.root()).functions();
            assertEquals(List.of("f", "g"), functions.stream().map(function -> function.name()).toList());
            assertEquals(7, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                functions.getFirst().body().statements().getFirst()).expression().orElseThrow()).value());
            assertTrue(DiagnosticCollector.collect(result).isEmpty());
        }
        final var conflict = CppPreprocessor.scan(new StringSource(
            "#define \\u00E9 7\n#define \\U000000E9 8\n"
            + "#define G(\\u00E9) \\u00E9\n#define G(\\U000000E9) \\U000000E9\n"));
        assertEquals(List.of("preprocessing.macroRedefinition", "preprocessing.macroRedefinition"),
            conflict.reports().stream().map(report -> report.diagnostic().code()).toList());
        assertEquals("8", conflict.macros().get("é").tokens().getFirst().spelling());
    }

    @Test
    void invalidMacroNamesParametersAndDefinedOperandsAreRejected() throws Exception {
        final var source = new StringSource("invalid-keys.cpp",
            "#define \\u00D7 7\n#define F(\\u0041) 8\n#define DUP(\\u00E9, \\U000000E9) 9\n"
            + "#ifdef \\u00D7\nint wrong() { return 0; }\n#endif\n"
            + "#ifndef \\u0041\nint wrong2() { return 0; }\n#endif\n"
            + "#if defined(\\u00D7)\nint wrong3() { return 0; }\n#endif\n"
            + "#undef \\u0041\nint f() { return 2; }\n");
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.macros().isEmpty());
        assertEquals(7, scan.reports().size());
        assertEquals(List.of("preprocessing.invalidMacroDirective", "preprocessing.invalidMacroDirective",
            "preprocessing.invalidMacroDirective", "preprocessing.invalidCondition", "preprocessing.invalidCondition",
            "preprocessing.invalidCondition", "preprocessing.invalidMacroDirective"), scan.reports().stream().map(report -> report.diagnostic().code()).toList());
        assertEquals("\\u00D7", source.text(scan.reports().get(0).diagnostic().fragment().orElseThrow()));
        assertEquals("\\u0041", source.text(scan.reports().get(1).diagnostic().fragment().orElseThrow()));
        assertEquals("\\u00D7", source.text(scan.reports().get(3).diagnostic().fragment().orElseThrow()));
        assertEquals("\\u0041", source.text(scan.reports().get(4).diagnostic().fragment().orElseThrow()));
        assertEquals("\\u00D7", source.text(scan.reports().get(5).diagnostic().fragment().orElseThrow()));
        assertEquals("\\u0041", source.text(scan.reports().get(6).diagnostic().fragment().orElseThrow()));
        final var boundarySource = new StringSource("bounded.cpp", "#define\n\\u00D7;\n");
        final var boundary = CppPreprocessor.scan(boundarySource);
        assertEquals(1, boundary.reports().size());
        assertEquals("#define", boundarySource.text(boundary.reports().getFirst().diagnostic().fragment().orElseThrow()));
        for (final String bad : List.of("\\u00D7", "\\u0041", "\\u00", "1name")) {
            assertThrows(IllegalArgumentException.class, () -> MacroOperation.define(bad + "=1"));
            assertThrows(IllegalArgumentException.class, () -> MacroOperation.undefine(bad));
        }
        assertTrue(CppIdentifier.validWrittenName("a".repeat(10000) + "\\u00E9"));
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                assertEquals(7, DiagnosticCollector.collect(result).size());
                final var functions = assertInstanceOf(TranslationUnit.class, result.root()).functions();
                assertEquals(List.of("f"), functions.stream().map(function -> function.name()).toList());
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                    functions.getFirst().body().statements().getFirst()).expression().orElseThrow()).value());
            }
        }
    }

    @Test
    void suppressionAndGeneratedRescanUseCanonicalKeyWithoutRewritingSpelling() {
        final var source = new StringSource("recursive.cpp",
            "#define \\u00E9 \\U000000E9\n"
            + "#define \\u00C9(x) \\U000000C9(x)\n"
            + "#define CALL \\u00C9\nint f() { \\u00e9; CALL(2); return 3; }\n");
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.reports().isEmpty());
        final var expansions = scan.expansions();
        assertEquals(2, expansions.size());
        assertEquals("\\U000000E9", expansions.getFirst().tokens().getFirst().spelling());
        assertTrue(expansions.getFirst().emissions().getFirst().unavailable());
        assertEquals(1, expansions.getFirst().traces().size());
        assertEquals("\\U000000C9", expansions.getLast().tokens().getFirst().spelling());
        assertTrue(expansions.getLast().emissions().getFirst().unavailable());
        assertEquals(2, expansions.getLast().traces().size());
    }

    @Test
    void aliasOperatorSpellingAndDefinitionNameSurviveJsonIndependently() throws Exception {
        final var source = new StringSource("aliases.cpp",
            "#define \\u00E9 7\n#define \\u00C9(x) x\n#define ALIAS \\U000000c9\n"
            + "int f() { \\U000000e9; return \\U000000c9(2); }\n"
            + "int g() { return ALIAS(3); }\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                final var statements = f.body().statements();
                final var first = assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow();
                final var second = assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow();
                for (int index = 0; index < 2; index++) {
                    final Node expression = index == 0 ? first : second;
                    final String raw = index == 0 ? "\\U000000e9" : "\\U000000c9";
                    final String defined = index == 0 ? "\\u00E9" : "\\u00C9";
                    final var expansion = only(result, expression, Relation.HAS_MACRO_EXPANSION);
                    assertEquals(defined, expansion.properties().get(Properties.NAME));
                    assertEquals(raw, expansion.properties().get(Properties.RAW_SPELLING));
                    final var definition = only(result, expansion, Relation.HAS_MACRO_DEFINITION);
                    assertEquals(defined, definition.properties().get(Properties.NAME));
                    final int defStart = source.text().indexOf("#define " + defined);
                    assertEquals(source.positionAt(defStart), definition.fragment().orElseThrow().begin());
                    assertEquals(source.positionAt(source.text().indexOf('\n', defStart)),
                        definition.fragment().orElseThrow().end());
                    final int start = source.text().lastIndexOf(raw);
                    assertEquals(source.positionAt(start), expansion.fragment().orElseThrow().begin());
                    final String invocationText = index == 0 ? raw : raw + "(2)";
                    assertEquals(source.positionAt(start + invocationText.length()), expansion.fragment().orElseThrow().end());
                    if (index == 1) {
                        final var call = only(result, expansion, Relation.HAS_MACRO_INVOCATION);
                        assertEquals(defined, call.properties().get(Properties.NAME));
                        assertEquals(raw, call.properties().get(Properties.RAW_SPELLING));
                        assertEquals(expansion.fragment().orElseThrow().begin(), call.fragment().orElseThrow().begin());
                        assertEquals(expansion.fragment().orElseThrow().end(), call.fragment().orElseThrow().end());
                        assertEquals(expansion.fragment().orElseThrow().source().name(), call.fragment().orElseThrow().source().name());
                    }
                }
                final var g = assertInstanceOf(TranslationUnit.class, result.root()).functions().getLast();
                final var value = assertInstanceOf(Return.class, g.body().statements().getFirst()).expression().orElseThrow();
                final var outer = only(result, value, Relation.HAS_MACRO_EXPANSION);
                final var nested = only(result, outer, Relation.NESTED_MACRO_EXPANSION);
                assertEquals("\\u00C9", nested.properties().get(Properties.NAME));
                assertEquals("\\U000000c9", nested.properties().get(Properties.RAW_SPELLING));
                final var call = only(result, nested, Relation.HAS_MACRO_INVOCATION);
                assertEquals("\\U000000c9", call.properties().get(Properties.RAW_SPELLING));
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, value).value());
            }
            final var ascii = parser.parse(new StringSource("ascii.cpp",
                "#define F(x) x\nint f() { return F(2); }\n"));
            final var restored = DirectiveLifecycleChecks.roundTrip(ascii);
            final var f = assertInstanceOf(TranslationUnit.class, restored.root()).functions().getFirst();
            final var value = assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow();
            final var expansion = only(restored, value, Relation.HAS_MACRO_EXPANSION);
            assertFalse(expansion.properties().containsKey(Properties.RAW_SPELLING));
            assertFalse(only(restored, expansion, Relation.HAS_MACRO_INVOCATION).properties()
                .containsKey(Properties.RAW_SPELLING));
        }
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var targets = DirectiveLifecycleChecks.targets(graph, node, relation);
        assertEquals(1, targets.size(), relation.name());
        return targets.getFirst();
    }
}
