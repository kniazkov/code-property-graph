/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LineMappingTest {
    @Nested
    @Statement(corpus = "cpp/03", id = "16.4/2", title = "Counting Source Lines")
    class CountingSourceLines {
        @Test
        void actualBuiltinCountsFourthPhysicalLineIncludingSplices() {
            for (final String newline : List.of("\n", "\r\n", "\r")) {
                try (var parser = new Parser(Language.CPP03)) {
                    for (final String input : List.of(
                        "// first" + newline + newline + "int f() {" + newline + "return __LINE__; }",
                        "// first" + newline + "int f() {" + newline + "return \\" + newline + "__LINE__; }")) {
                        assertEquals(List.of(4), integers(parser.parse(new StringSource(input))));
                    }
                }
            }
        }

        @Test
        void countsPhysicalNewlinesAcrossSplicesWithOriginalUtf16TextAndEof() {
            for (final String newline : List.of("\n", "\r\n", "\r")) {
                final String input = "int first();" + newline + "int th\\" + newline + "ird();" + newline
                    + "/* 😀 */ int fourth();";
                final var source = new StringSource("sample.cpp", input);
                try (var parser = new Parser(Language.CPP03)) {
                    final var graph = parser.parse(source);
                    final var functions = ((TranslationUnit) graph.root()).functions();
                    assertEquals(List.of("first", "third", "fourth"), functions.stream().map(f -> f.name()).toList());
                    final var middle = functions.get(1).fragment().orElseThrow();
                    assertEquals(2, middle.begin().line());
                    assertEquals(3, middle.end().line());
                    assertEquals("int th\\" + newline + "ird();", source.text(middle));
                    final var last = functions.getLast().fragment().orElseThrow();
                    assertEquals(4, last.begin().line());
                    assertEquals("/* 😀 */ ".length() + 1, last.begin().column());
                    assertEquals("int fourth();", source.text(last));
                    assertEquals(4, source.positionAt(input.length()).line());
                    assertEquals(input.length(), source.positionAt(input.length()).offset());
                    assertEquals(last, PresumedLocations.fragment(graph, functions.getLast()).orElseThrow());
                }
            }
        }
    }

    @Nested
    @Statement(corpus = "cpp/03", id = "16.4/3", title = "#line With a Digit Sequence")
    class NumericDirective {
        @Test
        void expandsAfterNumericRemapping() {
            try (var parser = new Parser(Language.CPP03)) {
                assertEquals(List.of(100), integers(parser.parse(new StringSource(
                    "int f() {\n#line 100\nreturn __LINE__;\n}"))));
            }
        }

        @Test
        void mapsDecimalBoundsAndRejectsInvalidOperandsWithoutReplacingTheMap() throws Exception {
            try (var parser = new Parser(Language.CPP03)) {
                final var source = new StringSource("main.cpp", """
                    #line 010
                    int ten();
                    #line 0
                    int twelve();
                    #line 32767
                    int edge();
                    int next_line();
                    #line 32768
                    #line -1
                    #line 10U
                    #line 0x10
                    #line 99999999999999999999999
                    #line +1
                    #if 0
                    #line 50
                    #line 0
                    #endif
                    int stable();
                    #line 1
                    int one();
                    """);
                final var graph = parser.parse(source);
                for (final var view : List.of(graph, roundTrip(graph))) {
                    assertEquals(List.of(2, 4, 6, 7, 18, 20), physical(view));
                    assertEquals(List.of(10, 12, 32767, 32768, 32779, 1), presumed(view));
                    assertEquals(3, view.edges(view.root()).stream().filter(e -> e.relation() == Relation.HAS_LINE_MAPPING).count());
                    final var errors = DiagnosticCollector.collect(view);
                    assertEquals(List.of(3, 8, 9, 10, 11, 12, 13),
                        errors.stream().map(d -> d.fragment().orElseThrow().begin().line()).toList());
                    assertTrue(errors.stream().allMatch(d -> d.code().equals("preprocessing.invalidLineNumber")));
                }
            }
        }

        @Test
        void splicedNumericDirectiveStartsAfterItsLastPhysicalLine() {
            for (final String newline : List.of("\n", "\r\n", "\r")) {
                try (var parser = new Parser(Language.CPP03)) {
                    final var graph = parser.parse(new StringSource("main.cpp",
                        "#line 0\\" + newline + "10" + newline + "int ten();"));
                    assertEquals(List.of(3), physical(graph));
                    assertEquals(List.of(10), presumed(graph));
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Nested
    @Statement(corpus = "cpp/03", id = "16.4/1", title = "The #line String Literal")
    class FilenameLiteral {
        @Test
        void validatesComputedLiteralWidthAndArity() {
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(new StringSource("physical.cpp", """
                    #define NAME "computed.cpp"
                    #define WIDE L"bad"
                    #define MANY "a" "b"
                    #line 20 NAME
                    int first();
                    #line 21 WIDE
                    #line 22 MANY
                    int next() { log(__FILE__); return __LINE__; }
                    """));
                assertEquals(List.of(20, 23), presumed(graph));
                assertEquals(List.of("computed.cpp"), PredefinedLocationTest.strings(graph));
                assertEquals(List.of(6, 7), DiagnosticCollector.collect(graph).stream()
                    .map(d -> d.fragment().orElseThrow().begin().line()).toList());
            }
        }

        @Test
        void anonymousSourceDecodesOneNarrowNameAndBadOperandsDoNotChangeIt() {
            final String name = "source" + (char) 92 + "path" + (char) 34 + "quote";
            final String literal = name.replace(String.valueOf((char) 92), String.valueOf((char) 92).repeat(2))
                .replace(String.valueOf((char) 34), "" + (char) 92 + (char) 34);
            final String text = "#line 100 \"" + literal + "\"\nint first();\n" + """
                #line 3 L"bad"
                #line 8 "one" "two"
                #line 9 "bad" 1
                int later();
                """;
            try (var parser = new Parser(Language.CPP03)) {
                final var source = new StringSource(text);
                final var graph = parser.parse(source);
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of(100, 104), presumed(graph));
                for (final var function : functions) {
                    assertEquals("", function.fragment().orElseThrow().source().name());
                    final var shown = PresumedLocations.fragment(graph, function).orElseThrow();
                    assertEquals(name, shown.source().name());
                    assertEquals(source.text(function.fragment().orElseThrow()), shown.source().text(shown));
                }
                assertEquals(List.of(3, 4, 5), DiagnosticCollector.collect(graph).stream()
                    .map(d -> d.fragment().orElseThrow().begin().line()).toList());
            }
        }
    }

    @Nested
    @Statement(corpus = "cpp/03", id = "16.4/4", title = "#line With a File Name")
    class MappingWithFilename {
        @Test
        void expandsBothBuiltinsAfterNamedRemapping() {
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(new StringSource("physical.cpp",
                    "#line 50 \"renamed.cpp\"\nint f() { log(__FILE__); return __LINE__; }"));
                assertEquals(List.of(50), integers(graph));
                assertEquals(List.of("renamed.cpp"), PredefinedLocationTest.strings(graph));
            }
        }

        @Test
        void numericCheckpointRetainsTheLatestFilenameAndJsonNeedsNoSourceText() throws Exception {
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(new StringSource("physical.cpp", """
                    #line 50 "renamed.cpp"
                    int first();
                    #line 70
                    int next();
                    #line 80 ""
                    int empty();
                    """));
                for (final var view : List.of(graph, roundTrip(graph))) {
                    assertEquals(List.of(50, 70, 80), presumed(view));
                    assertEquals(List.of("renamed.cpp", "renamed.cpp", ""),
                        ((TranslationUnit) view.root()).functions().stream()
                        .map(f -> PresumedLocations.fragment(view, f).orElseThrow().source().name()).toList());
                }
            }
        }
    }

    @Test
    void presumedPathsNeverEnterProviderOrChangeOnceAndRepeatedEntryIdentity() throws Exception {
        final var requests = new java.util.ArrayList<String>();
        final var backing = SourceProvider.inMemory(Map.of(
            "src/detail.h", """
                #ifdef MODE
                #line 8 "first.dsl"
                #else
                #line 20 "second.dsl"
                #endif
                int detail();
                #error repeated
                """,
            "src/once.h", "#pragma once\n#line 40 \"generated/once.dsl\"\nint single();"));
        final var provider = (SourceProvider) path -> {
            requests.add(path);
            return backing.read(path);
        };
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
            final var graph = parser.parse(new StringSource("src/main.cpp", """
                #line 52 "imaginary/kernel.dsl"
                #define MODE 1
                #include "detail.h"
                #undef MODE
                #include "detail.h"
                #include "once.h"
                #include "once.h"
                #line 70
                int tail();
                """));
            assertEquals(List.of("src/detail.h", "src/detail.h", "src/once.h", "src/once.h"), requests);
            for (final var view : List.of(graph, roundTrip(graph))) {
                assertEquals(List.of(11, 21, 40, 70), presumed(view));
                assertEquals(List.of("first.dsl", "second.dsl", "generated/once.dsl", "imaginary/kernel.dsl"),
                    ((TranslationUnit) view.root()).functions().stream()
                        .map(f -> PresumedLocations.fragment(view, f).orElseThrow().source().name()).toList());
                assertEquals(List.of("first.dsl", "second.dsl"), DiagnosticCollector.collect(view).stream()
                    .map(d -> PresumedLocations.fragment(view, d).orElseThrow().source().name()).sorted().toList());
                final var include = view.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::cast).filter(n -> n.name().equals("include")
                        && n.range().begin().line() == 3).findFirst().orElseThrow();
                final var displayed = PresumedLocations.fragment(view, include).orElseThrow();
                assertEquals("imaginary/kernel.dsl", displayed.source().name());
                assertEquals(53, displayed.begin().line());
            }
        }
    }

    @Test
    void repeatedIncludesHaveIndependentCheckpointsAndResumeTheParentThroughJson() throws Exception {
        final var source = new StringSource("main.cpp", """
            #line 100
            #define MODE 1
            #include "header.h"
            int first_parent();
            #undef MODE
            #include "header.h"
            int last_parent();
            """);
        final var provider = SourceProvider.inMemory(Map.of("header.h", """
            #ifdef MODE
            #line 500
            #else
            #line 700
            #endif
            int from_header();
            """));
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
            final var graph = parser.parse(source);
            for (final var view : List.of(graph, roundTrip(graph))) {
                assertEquals(List.of(6, 4, 6, 7), physical(view));
                assertEquals(List.of(503, 102, 701, 105), presumed(view));
                assertEquals(List.of("header.h", "main.cpp", "header.h", "main.cpp"),
                    ((TranslationUnit) view.root()).functions().stream()
                        .map(f -> PresumedLocations.fragment(view, f).orElseThrow().source().name()).toList());
            }
        }
    }

    static List<Integer> integers(final Graph graph) {
        return graph.nodes().stream().filter(com.kniazkov.cpg.tree.IntegerLiteral.class::isInstance)
            .map(com.kniazkov.cpg.tree.IntegerLiteral.class::cast).map(n -> n.value()).sorted().toList();
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }

    private static List<Integer> physical(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().stream().map(f -> f.fragment().orElseThrow().begin().line()).toList();
    }

    private static List<Integer> presumed(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().stream()
            .map(f -> PresumedLocations.fragment(graph, f).orElseThrow().begin().line()).toList();
    }
}
