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
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.LessThan;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.8/1", title = "Header Names")
class CppHeaderNameStatementTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/lexical/headers");

    @Test
    void exactIssueExampleResolvesOnlyExplicitSearchHeaderAndKeepsComparisonAfterJson() throws Exception {
        final String text = Files.readString(FIXTURES.resolve("header-example.cpp"));
        final String header = Files.readString(FIXTURES.resolve("cstddef"));
        assertEquals("#include <cstddef>\nint f(int a, int b) { return a < b; }\n", text);
        assertEquals("int marker();\n", header);
        final var source = new StringSource("src/main.cpp", text);
        final var tokens = PreprocessingLexer.lex(source);
        final var name = tokens.stream().filter(t -> t.kind() == PreprocessingLexer.Kind.HEADER_NAME)
            .findFirst().orElseThrow();
        assertEquals("<cstddef>", name.spelling());
        assertEquals(source.fragment(9, 18), name.fragment());
        final var comparison = tokens.stream().filter(t -> t.spelling().equals("<")).findFirst().orElseThrow();
        assertEquals(PreprocessingLexer.Kind.PUNCTUATOR, comparison.kind());
        assertEquals(text.indexOf("a < b") + 2, comparison.fragment().begin().offset());
        final var requests = new ArrayList<String>();
        final var original = parse(text, requests, Map.of("sdk/cstddef", header, "src/cstddef", "int wrong();"), 256);
        assertEquals(List.of("sdk/cstddef"), requests);
        for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var functions = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
            assertEquals(List.of("marker", "f"), functions.stream().map(Function::name).toList());
            final var marker = functions.getFirst();
            assertEquals("sdk/cstddef", marker.fragment().orElseThrow().source().name());
            final var include = assertInstanceOf(DirectiveOccurrence.class,
                CppFunctionMacroExpansionStatementTest.only(graph, marker, Relation.FROM_INCLUDE));
            assertEquals(DirectiveOccurrence.Outcome.INCLUDE_RESOLVED, include.outcome());
            assertEquals("sdk/cstddef", include.resolvedIncludeName());
            assertEquals("<cstddef>", graph.property(include, DirectiveOccurrence.INCLUDE_SPELLING).orElseThrow());
            assertEquals("sdk/cstddef", graph.property(include, DirectiveOccurrence.INCLUDE_ENTRY_PATH).orElseThrow());
            assertEquals(1, include.fragment().orElseThrow().begin().line());
            final var f = functions.getLast();
            final var less = assertInstanceOf(LessThan.class,
                assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
            assertSame(f.parameters().getFirst(), CppFunctionMacroExpansionStatementTest.only(graph, less.left(), Relation.REFERS_TO));
            assertSame(f.parameters().getLast(), CppFunctionMacroExpansionStatementTest.only(graph, less.right(), Relation.REFERS_TO));
            assertEquals(ComputedType.Kind.BOOL, assertInstanceOf(ComputedType.class,
                CppFunctionMacroExpansionStatementTest.only(graph, less, Relation.HAS_TYPE)).kind());
            final var range = less.fragment().orElseThrow();
            assertEquals("src/main.cpp", range.source().name());
            assertEquals("a < b", text.substring(range.begin().offset(), range.end().offset()));
        }
    }

    @Test
    void quotedAndComputedFormsResolveOnlyTheirOwnMappingAndRetainOrigins() throws Exception {
        final String text = """
            #define ANGLE <sdk.h>
            #define QUOTED "local.h"
            #include <sdk.h>
            #include "local.h"
            #include ANGLE
            #include QUOTED
            const char* literal() { return "local.h"; }
            """;
        final var source = new StringSource("src/main.cpp", text);
        final var tokens = PreprocessingLexer.lex(source);
        assertEquals(List.of("<sdk.h>", "\"local.h\""), tokens.stream()
            .filter(t -> t.kind() == PreprocessingLexer.Kind.HEADER_NAME).map(PreprocessingLexer.Token::spelling).toList());
        final var quoted = tokens.stream().filter(t -> t.spelling().equals("\"local.h\"")).toList();
        assertEquals(List.of(PreprocessingLexer.Kind.STRING_LITERAL, PreprocessingLexer.Kind.HEADER_NAME, PreprocessingLexer.Kind.STRING_LITERAL),
            quoted.stream().map(PreprocessingLexer.Token::kind).toList());
        for (final var token : quoted) {
            assertEquals(token.spelling(), source.text(token.fragment()));
        }
        final var files = Map.of("sdk/sdk.h", "int marker();", "src/local.h", "int local();");
        final var scan = CppPreprocessor.process(CppPreprocessor.snapshot(source),
            new TranslationUnitOptions(Path.of(""), List.of(Path.of("sdk")), List.of()), SourceProvider.inMemory(files));
        assertTrue(scan.reports().isEmpty());
        assertEquals(2, scan.computedIncludes().size());
        for (int i = 0; i < scan.computedIncludes().size(); i++) {
            final var expansion = scan.computedIncludes().get(i).expansions().getFirst();
            assertEquals(i == 0
                ? List.of(CppToken.Kind.LESS, CppToken.Kind.IDENTIFIER, CppToken.Kind.DOT, CppToken.Kind.IDENTIFIER, CppToken.Kind.GREATER)
                : List.of(CppToken.Kind.STRING_LITERAL), expansion.tokens().stream().map(CppToken::kind).toList());
            for (final var token : expansion.tokens()) {
                assertEquals(i == 0 ? "ANGLE" : "QUOTED", source.text(token.fragment()));
            }
        }
        final var requests = new ArrayList<String>();
        final var original = parse(text, requests, files, 256);
        assertEquals(List.of("sdk/sdk.h", "src/local.h", "sdk/sdk.h", "src/local.h"), requests);
        for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var directives = includes(graph);
            assertEquals(4, directives.size());
            assertEquals(List.of("<sdk.h>", "\"local.h\"", "ANGLE", "QUOTED"), directives.stream()
                .map(d -> graph.property(d, DirectiveOccurrence.INCLUDE_SPELLING).orElseThrow()).toList());
            for (int i = 0; i < directives.size(); i++) {
                final var d = directives.get(i);
                assertEquals(DirectiveOccurrence.Outcome.INCLUDE_RESOLVED, d.outcome());
                assertEquals(i % 2 == 0 ? "sdk/sdk.h" : "src/local.h", d.resolvedIncludeName());
                final var expansions = DirectiveLifecycleChecks.targets(graph, d, Relation.HAS_MACRO_EXPANSION);
                assertEquals(i < 2 ? 0 : 1, expansions.size());
                if (i >= 2) {
                    final var emitted = DirectiveLifecycleChecks.targets(graph, expansions.getFirst(), Relation.HAS_MACRO_TOKEN)
                        .stream().sorted(java.util.Comparator.comparingInt(n ->
                            CppFunctionMacroExpansionStatementTest.only(graph, n, Relation.MACRO_TOKEN_ORIGIN)
                                .fragment().orElseThrow().begin().offset())).toList();
                    assertEquals(i == 2 ? List.of("<", "sdk", ".", "h", ">") : List.of("\"local.h\""),
                        emitted.stream().map(n -> DirectiveLifecycleChecks.name(graph, n)).toList());
                    for (final var token : emitted) {
                        final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                        final var range = origin.fragment().orElseThrow();
                        assertEquals(DirectiveLifecycleChecks.name(graph, token),
                            text.substring(range.begin().offset(), range.end().offset()));
                    }
                }
            }
            assertEquals("local.h", graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                .map(StringLiteral.class::cast).findFirst().orElseThrow().value());
        }
    }

    @Test
    void outsideIncludeHeaderLookingTextIsOrdinarySyntaxAndDoesNotQueryProvider() throws Exception {
        final String text = "int bad() { return <cstddef>; }\nint tail() { return 3; }\n";
        final var source = new StringSource("src/main.cpp", text);
        final var tokens = PreprocessingLexer.lex(source);
        assertTrue(tokens.stream().noneMatch(t -> t.kind() == PreprocessingLexer.Kind.HEADER_NAME));
        final var angles = tokens.stream().filter(t -> t.spelling().equals("<") || t.spelling().equals(">")).toList();
        assertEquals(2, angles.size());
        for (final var token : angles) {
            assertEquals(PreprocessingLexer.Kind.PUNCTUATOR, token.kind());
            assertEquals(token.spelling(), source.text(token.fragment()));
        }
        assertTrue(CppLexer.lex(source).diagnostics().isEmpty());
        final var requests = new ArrayList<String>();
        final var original = parse(text, requests, Map.of("sdk/cstddef", "int wrong();"), 256);
        assertTrue(requests.isEmpty());
        for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
            final var findings = DiagnosticCollector.collect(graph);
            assertEquals(1, findings.size());
            final var finding = findings.getFirst();
            assertEquals(com.kniazkov.cpg.tree.Diagnostic.Phase.SYNTAX, finding.phase());
            assertEquals("expectedToken", finding.code());
            assertEquals(List.of("expression", "LESS"), finding.parameters());
            final var range = finding.fragment().orElseThrow();
            assertEquals("return <cstddef>;", text.substring(range.begin().offset(), range.end().offset()));
            assertEquals(3, DirectiveLifecycleChecks.value(graph, "tail").value());
            assertTrue(includes(graph).isEmpty());
        }
    }

    static Graph parse(final String text, final List<String> requests, final Map<String, String> files, final int depth) {
        final var backing = SourceProvider.inMemory(files);
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(path -> {
            requests.add(path);
            return backing.read(path);
        }).maxWorkers(1).build())) {
            return parser.parse(new StringSource("src/main.cpp", text),
                new TranslationUnitOptions(Path.of(""), List.of(Path.of("sdk")), List.of(), Map.of(), depth));
        }
    }

    static List<DirectiveOccurrence> includes(final Graph graph) {
        return graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance).map(DirectiveOccurrence.class::cast)
            .filter(d -> d.name().equals("include")).sorted(java.util.Comparator.comparingInt(
                d -> d.fragment().orElseThrow().begin().offset())).toList();
    }
}
