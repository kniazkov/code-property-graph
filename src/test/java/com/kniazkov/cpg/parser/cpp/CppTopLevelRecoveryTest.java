/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorLocation;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class CppTopLevelRecoveryTest {

    @Test
    void exactIssueExampleKeepsBothRecoverySpanAndPreciseFailureLocation() throws Exception {
        final String input = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/recover-top-level.cpp"));
        assertEquals("int bad( ;\nint next() { return 9; }\n", input);
        final var source = new StringSource("recover.cpp", input);
        final var strict = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(source)));
        assertEquals(source.fragment(9, 10), strict.fragment());
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                    assertEquals(2, unit.declarations().size());
                    final var error = check(graph, 0, source, "int bad( ;", ";", "expectedToken", List.of("type name", "SEMICOLON"));
                    assertSame(unit, graph.parent(error).orElseThrow());
                    assertSame(unit.declarations(), unit.children(Identifiers.DECLARATION));
                    final var function = assertInstanceOf(Function.class, unit.declarations().getLast());
                    assertSame(function, unit.functions().getFirst());
                    assertEquals("next", function.name());
                    assertEquals(9, DirectiveLifecycleChecks.value(graph, "next").value());
                    assertTrue(unit.classes().isEmpty());
                    assertEquals(1, DiagnosticCollector.collect(graph).size());
                    assertEquals(config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY,
                        !DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_DIAGNOSTIC).isEmpty());
                }
            }
        }
    }

    @Test
    void consecutiveBrokenHeadersAndStrayBraceAdvanceExactlyOnceEach() throws Exception {
        final var source = new StringSource("consecutive.cpp",
            "int first( ; int second( ; } class C {}; int next() { return 9; }");
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(5, unit.declarations().size());
                check(graph, 0, source, "int first( ;", ";", "expectedToken", List.of("type name", "SEMICOLON"));
                final var second = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(1));
                assertEquals("int second( ;", text(source, second.fragment().orElseThrow()));
                assertEquals(";", text(source, second.diagnosticFragment().orElseThrow()));
                check(graph, 2, source, "}", "}", "expectedToken", List.of("type name", "RIGHT_BRACE"));
                assertEquals("C", unit.classes().getFirst().name());
                assertEquals(9, DirectiveLifecycleChecks.value(graph, "next").value());
                assertEquals(3, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void eofReportsOneErrorAndDoesNotRepeatTheStickyToken() throws Exception {
        final var source = new StringSource("eof.cpp", "int ok();\nint bad(");
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(2, unit.declarations().size());
                assertEquals("ok", unit.functions().getFirst().name());
                final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().getLast());
                assertEquals("int bad(", text(source, error.fragment().orElseThrow()));
                assertEquals(source.positionAt(source.text().length()), error.diagnosticFragment().orElseThrow().begin());
                assertEquals(error.diagnosticFragment().orElseThrow().begin(), error.diagnosticFragment().orElseThrow().end());
                assertEquals(List.of("type name", "EOF"), error.parameters());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void malformedClassBodyNeverPromotesItsMembersAndMissingSemicolonKeepsNextHeader() throws Exception {
        final String input = "class Bad { int wrong( ; int hidden(); }; class Good {}; "
            + "class Missing {} int next() { return 9; }";
        final var source = new StringSource("classes.cpp", input);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(4, unit.declarations().size());
                check(graph, 0, source, "class Bad { int wrong( ; int hidden(); };", ";",
                    "expectedToken", List.of("type name", "SEMICOLON"));
                assertEquals("Good", unit.classes().getFirst().name());
                final var missing = check(graph, 2, source, "class Missing {}", "int",
                    "expectedToken", List.of("SEMICOLON", "INT"));
                assertEquals(source.positionAt(input.indexOf("int next")), missing.diagnosticFragment().orElseThrow().begin());
                assertEquals(List.of("next"), unit.functions().stream().map(Function::name).toList());
                assertEquals(9, DirectiveLifecycleChecks.value(graph, "next").value());
                assertEquals(2, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void damagedIncludedHeaderCannotConsumeIncludingFileDeclaration() throws Exception {
        for (final String header : List.of("int bad( ;\n", "int bad(\n")) {
            final var config = ParserConfiguration.builder(Language.CPP03)
                .sourceProvider(SourceProvider.inMemory(Map.of("bad.h", header))).build();
            try (var parser = new Parser(config)) {
                final var original = parser.parse(new StringSource("main.cpp", "#include \"bad.h\"\nint next() { return 9; }\n"));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    assertEquals(2, unit.declarations().size());
                    final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().getFirst());
                    final var discarded = error.fragment().orElseThrow();
                    assertEquals("bad.h", discarded.source().name());
                    assertEquals(0, discarded.begin().offset());
                    assertEquals(header.stripTrailing().length(), discarded.end().offset());
                    assertEquals("expectedToken", error.code());
                    final var locus = error.diagnosticFragment().orElseThrow();
                    if (header.contains(";")) {
                        assertEquals("bad.h", locus.source().name());
                        assertEquals(header.indexOf(';'), locus.begin().offset());
                        assertEquals(List.of("type name", "SEMICOLON"), error.parameters());
                    } else {
                        assertEquals("main.cpp", locus.source().name());
                        assertEquals(17, locus.begin().offset());
                        assertEquals(List.of("RIGHT_PAREN", "INT"), error.parameters());
                    }
                    assertEquals(1, DiagnosticCollector.collect(graph).size());
                    assertEquals(1, DirectiveLifecycleChecks.targets(graph, error, Relation.FROM_INCLUDE).size());
                    assertEquals(9, DirectiveLifecycleChecks.value(graph, "next").value());
                }
            }
        }
    }

    @Test
    void lexicalAndReservedFailuresKeepExactPrimarySiteAndNoDuplicateReports() throws Exception {
        final var source = new StringSource("lexical.cpp", "int @; int if(); int next() { return 9; }");
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var lexical = assertInstanceOf(ErrorDeclaration.class, ((TranslationUnit) graph.root()).declarations().getFirst());
                assertEquals("int @;", text(source, lexical.fragment().orElseThrow()));
                assertEquals("@", text(source, lexical.diagnosticFragment().orElseThrow()));
                assertEquals("lexicalError", lexical.code());
                final var reserved = check(graph, 1, source, "int if();", "if", "syntax.reservedIdentifier", List.of("if"));
                assertFalse(reserved.diagnosticFragment().equals(reserved.fragment()));
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(2, reports.size());
                assertEquals(Diagnostic.Phase.LEXICAL, reports.getFirst().phase());
                assertEquals(Diagnostic.Phase.SYNTAX, reports.getLast().phase());
                assertEquals(9, DirectiveLifecycleChecks.value(graph, "next").value());
            }
        }
    }

    @Test
    void macroGeneratedDamageAndReservedClassNameRetainOneErrorEach() throws Exception {
        final String input = "#define BAD int bad( ;\nBAD\nint class();\nint next() { return 9; }\n";
        final var source = new StringSource("macro.cpp", input);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(3, unit.declarations().size());
                final var macro = check(graph, 0, source, "BAD", "BAD", "expectedToken", List.of("type name", "SEMICOLON"));
                assertFalse(DirectiveLifecycleChecks.targets(graph, macro, Relation.HAS_MACRO_EXPANSION).isEmpty());
                check(graph, 1, source, "int class();", "class", "syntax.reservedIdentifier", List.of("class"));
                assertEquals(2, DiagnosticCollector.collect(graph).size());
                assertEquals(9, DirectiveLifecycleChecks.value(graph, "next").value());
            }
        }
    }

    @Test
    void errorLocationIsNotASecondErrorAndReplacementKeepsTheOriginalTree() throws Exception {
        final var source = new StringSource("replace.cpp", "int bad( ; int next();");
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var unit = (TranslationUnit) graph.root();
            final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().getFirst());
            final var site = assertInstanceOf(ErrorLocation.class, error.children(Identifiers.ERROR_LOCATION).getFirst());
            assertSame(error, graph.parent(site).orElseThrow());
            assertEquals(1, DiagnosticCollector.findings(graph).size());
            assertEquals(List.of(error), DiagnosticCollector.findings(graph).getFirst().anchors());
            final var rebuilt = assertInstanceOf(TranslationUnit.class, NodeReplacer.replace(unit,
                Map.of(error, new Function(null, "fixed", "int", List.of(), false, null))).orElseThrow());
            assertEquals(List.of("fixed", "next"), rebuilt.functions().stream().map(Function::name).toList());
            assertSame(unit.functions().getFirst(), rebuilt.functions().getLast());
            assertSame(error, unit.declarations().getFirst());
            final var movedSite = new ErrorLocation(source.fragment(0, 3));
            final var siteRebuilt = assertInstanceOf(TranslationUnit.class, NodeReplacer.replace(unit,
                Map.of(site, movedSite)).orElseThrow());
            final var moved = assertInstanceOf(ErrorDeclaration.class, siteRebuilt.declarations().getFirst());
            assertEquals(error.fragment(), moved.fragment());
            assertSame(movedSite, moved.children(Identifiers.ERROR_LOCATION).getFirst());
            assertEquals(movedSite.fragment(), moved.diagnosticFragment());
            final var builder = ErrorDeclaration.TYPE.builder();
            assertFalse(builder.valid());
            assertTrue(builder.setProperty(Properties.ERROR_CODE, error.code()));
            assertTrue(builder.setChildren(Identifiers.ERROR_LOCATION, List.of(site)));
            assertFalse(builder.setChildren(Identifiers.ERROR_LOCATION, List.of(site, movedSite)));
            assertTrue(builder.valid());
            assertEquals(site.fragment(), assertInstanceOf(ErrorDeclaration.class, builder.create()).diagnosticFragment());
        }
    }

    private static ErrorDeclaration check(final Graph graph, final int index, final StringSource source,
                                          final String discarded, final String locus, final String code,
                                          final List<String> parameters) {
        final var unit = (TranslationUnit) graph.root();
        final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(index));
        assertEquals(discarded, text(source, error.fragment().orElseThrow()));
        assertEquals(locus, text(source, error.diagnosticFragment().orElseThrow()));
        assertEquals(code, error.code());
        assertEquals(parameters, error.parameters());
        final var finding = DiagnosticCollector.findings(graph).stream().filter(item -> item.anchors().contains(error))
            .findFirst().orElseThrow();
        assertEquals(code, finding.diagnostic().code());
        assertEquals(parameters, finding.diagnostic().parameters());
        assertEquals(error.diagnosticFragment().orElseThrow().begin(), finding.diagnostic().fragment().orElseThrow().begin());
        assertEquals(error.diagnosticFragment().orElseThrow().end(), finding.diagnostic().fragment().orElseThrow().end());
        return error;
    }

    private static String text(final StringSource source, final Fragment range) {
        assertEquals(source.name(), range.source().name());
        return source.text().substring(range.begin().offset(), range.end().offset());
    }
}
