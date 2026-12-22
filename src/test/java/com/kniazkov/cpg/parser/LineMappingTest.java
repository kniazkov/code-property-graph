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
    @Statement(corpus = "cpp/03", id = "16.4/2", title = "Counting Source Lines",
        missing = "T1: Verify the actual __LINE__ predefined macro value once the macro is implemented.")
    class CountingSourceLines {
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
    @Statement(corpus = "cpp/03", id = "16.4/3", title = "#line With a Digit Sequence",
        missing = "T1: Verify the actual __LINE__ expansion after numeric remapping once predefined macros are implemented.")
    class NumericDirective {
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
