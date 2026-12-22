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
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ComputedLineTest {
    @Nested
    @Statement(corpus = "cpp/03", id = "16.4/5", title = "#line With Macro Tokens")
    class MacroOperands {
        @Test
        void expandsActualLineAfterComputedOperand() {
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(new StringSource(
                    "#define LINE 200\nint main() {\n#line LINE\nreturn __LINE__;\n}"));
                assertEquals(List.of(200), LineMappingTest.integers(graph));
            }
        }

        @Test
        void numericAndNamedFormsUseOneExpansionAndKeepTheirDefinitionLinks() throws Exception {
            try (var parser = new Parser(Language.CPP03)) {
                final var original = parser.parse(new StringSource("main.cpp", """
                    #define NUMBER 77
                    #define FILE "expanded.cpp"
                    #define LOC NUMBER FILE
                    #define ALIAS LOC
                    #define STRINGIZE(x) #x
                    #line NUMBER
                    int numeric();
                    #line NUMBER FILE
                    int separate();
                    #line ALIAS
                    int nested();
                    #line 90 STRINGIZE(stringized.cpp)
                    int stringized();
                    #line 50 "FILE"
                    int direct();
                    """));
                for (final var graph : List.of(original, roundTrip(original))) {
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    final var functions = ((TranslationUnit) graph.root()).functions();
                    final var presumed = functions.stream().map(f -> PresumedLocations.fragment(graph, f).orElseThrow()).toList();
                    assertEquals(List.of(77, 77, 77, 90, 50), presumed.stream().map(f -> f.begin().line()).toList());
                    assertEquals(List.of("main.cpp", "expanded.cpp", "expanded.cpp", "stringized.cpp", "FILE"),
                        presumed.stream().map(f -> f.source().name()).toList());
                    assertEquals(List.of(7, 9, 11, 13, 15),
                        functions.stream().map(f -> f.fragment().orElseThrow().begin().line()).toList());
                    final var directives = lines(graph);
                    assertEquals(List.of(6, 8, 10, 12, 14), directives.stream().map(n -> n.range().begin().line()).toList());
                    assertEquals(List.of("NUMBER"), names(graph, targets(graph, directives.get(0), Relation.HAS_MACRO_EXPANSION)));
                    assertEquals(List.of("FILE", "NUMBER"), names(graph, targets(graph, directives.get(1), Relation.HAS_MACRO_EXPANSION)));
                    final var nested = targets(graph, directives.get(2), Relation.HAS_MACRO_EXPANSION).getFirst();
                    assertEquals(List.of("ALIAS"), names(graph, List.of(nested)));
                    assertEquals(List.of("LOC"), names(graph, targets(graph, nested, Relation.NESTED_MACRO_EXPANSION)));
                    assertEquals(List.of("STRINGIZE"), names(graph, targets(graph, directives.get(3), Relation.HAS_MACRO_EXPANSION)));
                    assertTrue(targets(graph, directives.getLast(), Relation.HAS_MACRO_EXPANSION).isEmpty());
                    for (final var directive : directives) {
                        for (final var expansion : targets(graph, directive, Relation.HAS_MACRO_EXPANSION)) {
                            assertEquals(names(graph, List.of(expansion)),
                                names(graph, targets(graph, expansion, Relation.HAS_MACRO_DEFINITION)));
                        }
                    }
                }
            }
        }

        @Test
        void invalidExpandedFormsAndExpansionFailuresReportOnceWithoutConsumingFollowingSource() {
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(new StringSource("main.cpp", """
                    #define EMPTY
                    #define TRAILING 17 "name" 5
                    #define WIDE 18 L"bad"
                    #define PAIR 19 "a" "b"
                    #define ARG(x, y) x
                    #define PASTE(x, y) x ## y
                    #line 40 "kept.cpp"
                    #line EMPTY
                    #line TRAILING
                    #line WIDE
                    #line PAIR
                    #line ARG(1)
                    #line PASTE(+, *)
                    #if 0
                    #line ARG(1)
                    #line PAIR
                    #endif
                    int following();
                    """));
                assertEquals(List.of(8, 9, 10, 11, 12, 13), DiagnosticCollector.collect(graph).stream()
                    .map(d -> d.fragment().orElseThrow().begin().line()).toList());
                assertTrue(DiagnosticCollector.collect(graph).stream()
                    .allMatch(d -> d.code().equals("preprocessing.invalidLineNumber")));
                final var directives = lines(graph);
                assertEquals(7, directives.size());
                final var pair = directives.get(4);
                assertEquals(List.of("PAIR"), names(graph, targets(graph, pair, Relation.HAS_MACRO_EXPANSION)));
                final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                assertEquals("following", function.name());
                final var presumed = PresumedLocations.fragment(graph, function).orElseThrow();
                assertEquals(50, presumed.begin().line());
                assertEquals("kept.cpp", presumed.source().name());
            }
        }
    }

    @Test
    void anInvalidHeaderDirectiveKeepsTheHeaderMapAndReturnRestoresTheParentMap() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(SourceProvider.inMemory(Map.of(
            "header.h", """
                #define HEADER_LOC 8 "header.dsl"
                #line HEADER_LOC
                #define BAD 12 "a" "b"
                #line BAD
                int detail();
                """))).build())) {
            final var graph = parser.parse(new StringSource("main.cpp", """
                #define PARENT 100 "parent.dsl"
                #line PARENT
                #include "header.h"
                int tail();
                """));
            for (final var view : List.of(graph, roundTrip(graph))) {
                final var functions = ((TranslationUnit) view.root()).functions();
                assertEquals(List.of("detail", "tail"), functions.stream().map(f -> f.name()).toList());
                final var presumed = functions.stream().map(f -> PresumedLocations.fragment(view, f).orElseThrow()).toList();
                assertEquals(List.of(10, 101), presumed.stream().map(f -> f.begin().line()).toList());
                assertEquals(List.of("header.dsl", "parent.dsl"), presumed.stream().map(f -> f.source().name()).toList());
                final var diagnostics = DiagnosticCollector.collect(view);
                assertEquals(1, diagnostics.size());
                assertEquals("header.h", diagnostics.getFirst().fragment().orElseThrow().source().name());
            }
        }
    }

    private static List<DirectiveOccurrence> lines(final Graph graph) {
        return graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance).map(DirectiveOccurrence.class::cast)
            .filter(n -> n.name().equals("line")).sorted(Comparator.comparingInt(n -> n.range().begin().line())).toList();
    }

    private static List<Node> targets(final Graph graph, final Node from, final Relation relation) {
        return graph.edges(from).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }

    private static List<String> names(final Graph graph, final List<Node> nodes) {
        return nodes.stream().map(n -> graph.property(n, Properties.NAME).orElseThrow()).sorted().toList();
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }
}
