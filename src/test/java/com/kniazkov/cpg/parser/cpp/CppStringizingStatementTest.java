/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.StringLiteral;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.2/2", title = "How # Stringizes")
class CppStringizingStatementTest {
    @Test
    void normalizesWhitespaceWithoutExpandingOrChangingLiteralSpellings() throws Exception {
        final String source = "#define N 16\n#define STR(x) #x\n"
            + "int f() { log(STR( N )); log(STR( a /* gap */ b )); log(STR(\"a\\\"b\\\\c\")); return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var strings = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).sorted(java.util.Comparator.comparingInt(
                        n -> n.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(List.of("N", "a b", "\"a\\\"b\\\\c\""), strings.stream().map(StringLiteral::value).toList());
                final var item = strings.get(1);
                final var raw = CppFunctionMacroExpansionStatementTest.only(graph, item, Relation.MACRO_ARGUMENT_ORIGIN);
                assertEquals("a /* gap */ b", CppMacroArgumentCountStatementTest.text(source, raw));
                assertEquals("STR( a /* gap */ b )", CppMacroArgumentCountStatementTest.text(source, item));
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, item, Relation.HAS_MACRO_EXPANSION);
                final var definition = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_DEFINITION);
                assertEquals("#define STR(x) #x", CppMacroArgumentCountStatementTest.text(source, definition));
            }
        }
    }
    @Test
    void generatedInvocationsUseExpandedTokensAndKeepSeparateLineageAfterJson() throws Exception {
        final String source = """
            #define N 16
            #define STR(x) #x
            #define XSTR(x) STR(x)
            #define TAG(x) STR(id x)
            int f() { log(STR(N)); log(XSTR(N)); log(TAG(N)); log(XSTR(8)); return 0; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var roundTrip = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            for (final var graph : List.of(original, roundTrip)) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var strings = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).sorted(java.util.Comparator.comparingInt(
                        item -> item.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(List.of("N", "16", "id 16", "8"), strings.stream().map(StringLiteral::value).toList());
                final var root = CppFunctionMacroExpansionStatementTest.only(graph, strings.get(1), Relation.HAS_MACRO_EXPANSION);
                final var inner = graph.edges(root).stream().filter(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)
                    .map(e -> e.node()).filter(n -> graph.property(n, com.kniazkov.cpg.tree.Properties.NAME)
                        .orElseThrow().equals("STR")).findFirst().orElseThrow();
                final var invocation = CppFunctionMacroExpansionStatementTest.only(graph, inner, Relation.HAS_MACRO_INVOCATION);
                final var argument = CppFunctionMacroExpansionStatementTest.only(graph, invocation, Relation.HAS_MACRO_ARGUMENT);
                final var token = CppFunctionMacroExpansionStatementTest.only(graph, argument, Relation.HAS_MACRO_TOKEN);
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("16", CppMacroArgumentCountStatementTest.text(source, origin));
                final var raw = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_ARGUMENT_ORIGIN);
                assertEquals("N", CppMacroArgumentCountStatementTest.text(source, raw));
            }
        }
    }


    @Test
    void cpp03EscapesLiteralUcnButNotIdentifierUcnAndKeepsOneNarrowTokenAfterJson() throws Exception {
        final String source = """
            #define STR(x) #x
            #define XSTR(x) STR(x)
            #define NARROW "\\u03B1"
            #define WIDE L'\\U000003B2'
            #define GENERATED STR("\\u03B1")
            const char* spacing() { return STR(  alpha   /* gap */ beta  ); }
            const char* narrow() { return STR("\\u03B1"); }
            const char* wide() { return STR(L'\\U000003B2'); }
            const char* character() { return STR('\\\\"'); }
            const char* escapes() { return STR("a\\"b\\\\c"); }
            const char* bare() { return STR(\\u03B1); }
            const char* generated() { return GENERATED; }
            const char* wrapper() { return XSTR(NARROW); }
            const char* wrapperWide() { return XSTR(WIDE); }
            const char* charQuote() { return STR('\\"'); }
            const char* charSlash() { return STR('\\\\'); }
            #include STR(tile.h)
            #line 42 STR(\\u03B1)
            int line() { return __LINE__; }
            """;
        // GCC C++03 preprocessing oracle: these are actual emitted spellings, not decoded values.
        final List<String> spellings = List.of(
            "\"alpha beta\"", "\"\\\"\\\\u03B1\\\"\"", "\"L'\\\\U000003B2'\"", "\"'\\\\\\\\\\\"'\"", "\"\\\"a\\\\\\\"b\\\\\\\\c\\\"\"",
            "\"\\u03B1\"", "\"\\\"\\\\u03B1\\\"\"", "\"\\\"\\\\u03B1\\\"\"", "\"L'\\\\U000003B2'\"", "\"'\\\\\\\"'\"", "\"'\\\\\\\\'\"");
        final List<String> values = List.of(
            "alpha beta", "\"\\u03B1\"", "L'\\U000003B2'", "'\\\\\"'", "\"a\\\"b\\\\c\"", "α",
            "\"\\u03B1\"", "\"\\u03B1\"", "L'\\U000003B2'", "'\\\"'", "'\\\\'");
        final var requests = new java.util.ArrayList<String>();
        final var provider = com.kniazkov.cpg.parser.SourceProvider.inMemory(java.util.Map.of(
            "tile.h", "int header() { return 11; }"));
        try (var parser = new Parser(com.kniazkov.cpg.parser.ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(path -> {
                requests.add(path);
                return provider.read(path);
            }).build())) {
            final var original = parser.parse(new StringSource("main.cpp", source));
            assertEquals(List.of("tile.h"), requests);
            final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of("spacing", "narrow", "wide", "character", "escapes", "bare", "generated",
                    "wrapper", "wrapperWide", "charQuote", "charSlash", "header", "line"),
                    functions.stream().map(function -> function.name()).toList());
                for (int index = 0; index < spellings.size(); index++) {
                    final var literal = assertInstanceOf(StringLiteral.class, assertInstanceOf(Return.class,
                        functions.get(index).body().statements().getFirst()).expression().orElseThrow());
                    assertFalse(literal.wide());
                    assertTrue(literal.parts().isEmpty());
                    assertEquals(values.get(index), literal.value());
                    final var expansion = only(graph, literal, Relation.HAS_MACRO_EXPANSION);
                    final var emitted = only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                    assertEquals(spellings.get(index), graph.property(emitted, Properties.NAME).orElseThrow());
                    assertEquals(emitted, only(graph, literal, Relation.STRING_PART_ORIGIN));
                    if (index < 6 || index == 9 || index == 10) {
                        final var raw = only(graph, literal, Relation.MACRO_ARGUMENT_ORIGIN);
                        assertEquals(index == 0 ? "alpha   /* gap */ beta" : index == 5
                            ? spellings.get(index).substring(1, spellings.get(index).length() - 1) : values.get(index), CppMacroArgumentCountStatementTest.text(source, raw));
                        assertEquals(raw, only(graph, emitted, Relation.MACRO_ARGUMENT_ORIGIN));
                        assertEquals("#define STR(x) #x", CppMacroArgumentCountStatementTest.text(source,
                            only(graph, expansion, Relation.HAS_MACRO_DEFINITION)));
                    }
                }
                final var nestedRoot = only(graph, assertInstanceOf(Return.class,
                    functions.get(7).body().statements().getFirst()).expression().orElseThrow(), Relation.HAS_MACRO_EXPANSION);
                final var inner = graph.edges(nestedRoot).stream().filter(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)
                    .map(e -> e.node()).filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("STR"))
                    .findFirst().orElseThrow();
                final var innerRaw = only(graph, only(graph, inner, Relation.HAS_MACRO_INVOCATION), Relation.HAS_MACRO_ARGUMENT);
                final var token = only(graph, innerRaw, Relation.HAS_MACRO_TOKEN);
                assertEquals(values.get(1), graph.property(token, Properties.NAME).orElseThrow());
                final var origin = only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals(values.get(1), CppMacroArgumentCountStatementTest.text(source, origin));
                assertEquals(3, origin.fragment().orElseThrow().begin().line());
                assertEquals("NARROW", CppMacroArgumentCountStatementTest.text(source,
                    only(graph, token, Relation.MACRO_ARGUMENT_ORIGIN)));
                final var line = functions.getLast();
                assertEquals(42, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                    line.body().statements().getFirst()).expression().orElseThrow()).value());
                assertEquals(19, line.fragment().orElseThrow().begin().line());
                final var presumed = com.kniazkov.cpg.graph.PresumedLocations.fragment(graph, line).orElseThrow();
                assertEquals(42, presumed.begin().line());
                assertEquals("α", presumed.source().name());
            }
        }
    }

    @Test
    void rejectsInvalidStringizationBeforeOrdinaryOrDirectiveConsumersAndRecoversAfterJson() throws Exception {
        final String source = """
            #define STR(x) #x
            #define BROKEN STR(\\)
            const char* direct() { return STR(\\); }
            const char* generated() { return BROKEN; }
            const char* unknownEscape() { return STR(\\q); }
            #include STR(\\)
            #include BROKEN
            #line 42 STR(\\)
            #if STR(\\)
            #endif
            #include STR(tile.h)
            #line 25
            int tail() { return __LINE__; }
            """;
        final var requests = new java.util.ArrayList<String>();
        final var provider = com.kniazkov.cpg.parser.SourceProvider.inMemory(java.util.Map.of(
            "tile.h", "int header() { return 11; }"));
        try (var parser = new Parser(com.kniazkov.cpg.parser.ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(path -> {
                requests.add(path);
                return provider.read(path);
            }).build())) {
            final var original = parser.parse(new StringSource("main.cpp", source));
            assertEquals(List.of("tile.h"), requests);
            final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(List.of("preprocessing.invalidStringization", "preprocessing.invalidStringization",
                    "preprocessing.invalidStringization", "preprocessing.invalidInclude", "preprocessing.invalidInclude",
                    "preprocessing.invalidLineNumber", "preprocessing.invalidCondition"),
                    diagnostics.stream().map(item -> item.code()).toList());
                assertEquals(List.of(3, 4, 5, 6, 7, 8, 9), diagnostics.stream()
                    .map(item -> item.fragment().orElseThrow().begin().line()).toList());
                assertTrue(diagnostics.stream().allMatch(item ->
                    item.phase() == com.kniazkov.cpg.tree.Diagnostic.Phase.PREPROCESSING));
                assertEquals(0, graph.treeNodes().stream().filter(StringLiteral.class::isInstance).count());
                assertEquals(List.of("direct", "generated", "unknownEscape", "header", "tail"),
                    ((TranslationUnit) graph.root()).functions().stream().map(function -> function.name()).toList());
                assertEquals(List.of(11, 25), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
            }
        }
    }

    @Test
    void invalidTokenBoundaryCannotBeHiddenByASecondStringizationOrHeaderLookup() {
        final String source = """
            #define STR(x) #x
            #define XSTR(x) STR(x)
            const char* broken() { return STR(\\"x"); }
            const char* swallowed() { return XSTR(STR(\\)); }
            #include STR(\\)
            int tail() { return 7; }
            """;
        final var requests = new java.util.ArrayList<String>();
        try (var parser = new Parser(com.kniazkov.cpg.parser.ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(path -> {
                requests.add(path);
                return java.util.Optional.empty();
            }).build())) {
            final var graph = parser.parse(new StringSource("main.cpp", source));
            assertTrue(requests.isEmpty());
            assertEquals(List.of("preprocessing.invalidStringization", "preprocessing.invalidStringization",
                "preprocessing.invalidInclude"), DiagnosticCollector.collect(graph).stream().map(item -> item.code()).toList());
            assertEquals(List.of(7), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
        }
    }

    @Test
    void phaseFourLiteralValidationDoesNotTranslateTrigraphsCreatedAfterSplicing() throws Exception {
        final String source = """
            #define STR(x) #x
            #define GENERATED STR(??\\
            /)
            const char* direct() { return STR(??\\
            /); }
            const char* generated() { return GENERATED; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var before = parser.parse(source);
            final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(before));
            for (final var graph : List.of(before, restored)) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var literals = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).toList();
                assertEquals(2, literals.size());
                for (final var literal : literals) {
                    assertEquals("??/", literal.value());
                    assertFalse(literal.wide());
                    assertEquals("\"??/\"", graph.property(only(graph, literal, Relation.STRING_PART_ORIGIN),
                        Properties.NAME).orElseThrow());
                }
            }
        }
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        return CppFunctionMacroExpansionStatementTest.only(graph, node, relation);
    }
}
