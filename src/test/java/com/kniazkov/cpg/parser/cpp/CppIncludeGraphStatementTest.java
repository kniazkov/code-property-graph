/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class CppIncludeGraphStatementTest {
    @Nested
    @Statement(corpus = "cpp/03", id = "16.2/1", title = "Source File Inclusion")
    class SourceFileInclusion {
        @Test
        void processesConfiguredHeaderAndKeepsSyntax() throws Exception {
            final String input = """
                #include <cassert>
                #include "alpha.h"
                #include "beta.h"
                int value() { return ALPHA + BETA; }
                """;
            final var sources = Map.of("vendor/cassert", "int assertion();",
                "src/alpha.h", "#define ALPHA 2", "src/beta.h", "#define BETA 5");
            final var scan = CppPreprocessor.process(CppPreprocessor.snapshot(new StringSource("src/kernel.cpp", input)),
                new TranslationUnitOptions(Path.of(""), List.of(Path.of("vendor")), List.of()),
                SourceProvider.inMemory(sources));
            assertEquals(List.of("vendor/cassert", "src/alpha.h", "src/beta.h"), scan.occurrences().stream()
                .filter(directive -> directive.outcome() == DirectiveOccurrence.Outcome.INCLUDE_RESOLVED)
                .map(DirectiveOccurrence::resolvedIncludeName).toList());
            assertEquals(List.of(), scan.reports());

            final var graph = parse(input, sources);
            for (final var copy : List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)))) {
                assertEquals(List.of("assertion", "value"), names(copy));
                final var functions = ((TranslationUnit) copy.root()).functions();
                final var standard = target(copy, functions.getFirst(), Relation.FROM_INCLUDE);
                assertEquals("vendor/cassert", ((DirectiveOccurrence) standard).resolvedIncludeName());
                final var sum = (BinaryOperator) value(functions.getLast());
                final var operands = List.of((IntegerLiteral) sum.left(), (IntegerLiteral) sum.right());
                assertEquals(List.of(2, 5), operands.stream().map(IntegerLiteral::value).toList());
                for (int index = 0; index < operands.size(); index++) {
                    final String expected = List.of("src/alpha.h", "src/beta.h").get(index);
                    final var expansion = target(copy, operands.get(index), Relation.HAS_MACRO_EXPANSION);
                    final var definition = target(copy, expansion, Relation.HAS_MACRO_DEFINITION);
                    assertEquals(expected, definition.fragment().orElseThrow().source().name());
                    final var include = (DirectiveOccurrence) target(copy, definition, Relation.FROM_INCLUDE);
                    assertEquals(expected, include.resolvedIncludeName());
                }
            }
        }
    }

    @Nested
    @Statement(corpus = "cpp/03", id = "16.2/2", title = "Angle-Bracket Inclusion")
    class AngleBracketInclusion {
        @Test
        void substitutesConfiguredAngleHeader() throws Exception {
            final var graph = parse("#include <api.h>\nint tail();", Map.of(
                "src/api.h", "int wrong();", "vendor/api.h", "int api();"));
            assertEquals(List.of("api", "tail"), names(graph));
        }
    }

    @Nested
    @Statement(corpus = "cpp/03", id = "16.2/3", title = "Quoted Inclusion")
    class QuotedInclusion {
        @Test
        void prefersLocalThenFallsBackToConfiguredAngleSearch() throws Exception {
            final String source = "#include \"local.h\"\n#include \"fallback.h\"\nint tail();";
            final var graph = parse(source, Map.of("src/local.h", "int local();",
                "vendor/local.h", "int wrong();", "vendor/fallback.h", "int fallback();"));
            assertEquals(List.of("local", "fallback", "tail"), names(graph));
        }
    }

    @Test
    void nestedGraphRetainsPhysicalOriginsDefinitionChainAndCallsAcrossJson() throws Exception {
        final var graph = parse("""
            #define WIDTH 16
            #include <sdk/tile.h>
            int width() { return TILE_SIZE; }
            int run() { return read_tile(); }
            """, Map.of("vendor/sdk/tile.h", "#include \"config.h\"\nint read_tile();",
                         "vendor/sdk/config.h", "#define TILE_SIZE WIDTH\n", "src/config.h", "#define TILE_SIZE 7"));
        checkNested(graph);
        checkNested(GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }

    @Test
    void repeatedHeaderUsesDistinctDirectiveOrdinalsAndPhysicalOwners() throws Exception {
        final var graph = parse("""
            #define ITEM first
            #include <item.h>
            #define ITEM second
            #include <item.h>
            """, Map.of("vendor/item.h", "int ITEM();\n#undef ITEM"));
        assertEquals(List.of("first", "second"), names(graph));
        final var functions = ((TranslationUnit) graph.root()).functions();
        final var first = target(graph, functions.getFirst(), Relation.FROM_INCLUDE);
        final var second = target(graph, functions.getLast(), Relation.FROM_INCLUDE);
        assertNotSame(first, second);
        assertEquals(1, graph.property(first, DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow());
        assertEquals(2, graph.property(second, DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow());
    }

    @Test
    void projectUnitsKeepSeparateMacroStatesAndIncludeOrdinals() {
        final var provider = SourceProvider.inMemory(Map.of("vendor/once.h", """
            #ifndef MARKER
            #define MARKER 1
            int ITEM();
            #endif
            """));
        final var first = new com.kniazkov.cpg.tree.StringSource("src/unit.cpp", "#include <once.h>");
        final var second = new com.kniazkov.cpg.tree.StringSource(first.name(), first.text());
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).maxWorkers(2).build())) {
            final var inputs = List.of(first, second).stream().map(source -> new Parser.ProjectInput(source,
                new TranslationUnitOptions(Path.of(""), List.of(Path.of("vendor")),
                    List.of(TranslationUnitOptions.MacroOperation.define("ITEM=" + (source == first ? "first" : "second"))))))
                .toList();
            final var graph = parser.parseProjectUnits(inputs);
            final var units = ((com.kniazkov.cpg.tree.Project) graph.root()).translationUnits();
            final var a = units.getFirst().functions().getFirst();
            final var b = units.getLast().functions().getFirst();
            assertEquals(List.of("first", "second"), List.of(a.name(), b.name()));
            final var one = target(graph, a, Relation.FROM_INCLUDE);
            final var two = target(graph, b, Relation.FROM_INCLUDE);
            assertNotSame(one, two);
            assertEquals(1, graph.property(one, DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow());
            assertEquals(1, graph.property(two, DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow());
        }
    }

    private static void checkNested(final Graph graph) {
        assertEquals(List.of("read_tile", "width", "run"), names(graph));
        final var functions = ((TranslationUnit) graph.root()).functions();
        final var declaration = functions.getFirst();
        assertEquals("vendor/sdk/tile.h", declaration.fragment().orElseThrow().source().name());
        assertEquals(2, declaration.fragment().orElseThrow().begin().line());
        final var outer = target(graph, declaration, Relation.FROM_INCLUDE);
        final var inner = target(graph, outer, Relation.HAS_NESTED_INCLUDE);
        assertEquals(1, graph.property(outer, DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow());
        assertEquals(2, graph.property(inner, DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow());
        final var literal = value(functions.get(1));
        assertEquals(16, ((IntegerLiteral) literal).value());
        final var expansion = target(graph, literal, Relation.HAS_MACRO_EXPANSION);
        final var tile = target(graph, expansion, Relation.HAS_MACRO_DEFINITION);
        assertEquals("vendor/sdk/config.h", tile.fragment().orElseThrow().source().name());
        assertEquals(inner, target(graph, tile, Relation.FROM_INCLUDE));
        final var width = target(graph, target(graph, expansion, Relation.NESTED_MACRO_EXPANSION), Relation.HAS_MACRO_DEFINITION);
        assertEquals("src/kernel.cpp", width.fragment().orElseThrow().source().name());
        assertEquals(1, width.fragment().orElseThrow().begin().line());
        assertEquals(declaration, target(graph, value(functions.getLast()), Relation.CALLS));
    }

    private static Node value(final com.kniazkov.cpg.tree.Function function) {
        return ((Return) function.body().statements().getFirst()).expression().orElseThrow();
    }

    private static Node target(final Graph graph, final Node from, final Relation relation) {
        final var matches = graph.edges(from).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, matches.size(), relation.toString());
        return matches.getFirst().node();
    }

    private static List<String> names(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().stream().map(function -> function.name()).toList();
    }

    private static Graph parse(final String source, final Map<String, String> inputs) {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(inputs)).maxWorkers(1).build())) {
            return parser.parse(new com.kniazkov.cpg.tree.StringSource("src/kernel.cpp", source),
                new TranslationUnitOptions(Path.of(""), List.of(Path.of("vendor")), List.of()));
        }
    }
}
