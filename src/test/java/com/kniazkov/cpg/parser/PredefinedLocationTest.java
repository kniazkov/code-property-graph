/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.MacroOrigin;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PredefinedLocationTest {
    @Test
    void resolvesOuterUseThroughHeaderDefinitionsAndRestoresCallerMapping() throws Exception {
        final var provider = SourceProvider.inMemory(Map.of("src/header.h", """
            #define WHERE __LINE__
            #define LOCATION() WHERE
            #line 90 "header.dsl"
            int header() { log(__FILE__); return LOCATION(); }
            """));
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
            final var graph = parser.parse(new StringSource("src/kernel.cpp", """
                int first() { log(__FILE__); return __LINE__; }
                #line 51 "kernel.dsl"
                #include "header.h"
                int second() { log(__FILE__); return LOCATION(); }
                #if __LINE__ > 0
                int third();
                #else
                #error not_selected
                #endif
                """));
            for (final var view : List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)))) {
                assertTrue(DiagnosticCollector.collect(view).isEmpty());
                assertEquals(List.of(1, 52, 90), LineMappingTest.integers(view));
                assertEquals(List.of("header.dsl", "kernel.dsl", "src/kernel.cpp"), strings(view));
                final var outer = view.nodes().stream().filter(n -> n.type() == MacroOrigin.MacroExpansion.TYPE)
                    .filter(n -> named(view, n).equals("LOCATION") && n.fragment().orElseThrow().source().name().equals("src/kernel.cpp"))
                    .findFirst().orElseThrow();
                final var where = target(view, outer, Relation.NESTED_MACRO_EXPANSION);
                assertEquals("WHERE", named(view, where));
                final var builtIn = target(view, where, Relation.NESTED_MACRO_EXPANSION);
                assertEquals("__LINE__", named(view, builtIn));
                assertEquals(4, builtIn.fragment().orElseThrow().begin().line());
                assertEquals("src/kernel.cpp", builtIn.fragment().orElseThrow().source().name());
                assertEquals("src/header.h", target(view, where, Relation.HAS_MACRO_DEFINITION)
                    .fragment().orElseThrow().source().name());
                final var definition = target(view, builtIn, Relation.HAS_MACRO_DEFINITION);
                assertEquals("builtIn", view.property(definition, MacroOrigin.MACRO_KIND).orElseThrow());
                assertTrue(definition.fragment().isEmpty());
                final var emitted = target(view, builtIn, Relation.HAS_MACRO_TOKEN);
                assertEquals("52", named(view, emitted));
                final var origin = target(view, emitted, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("__LINE__", named(view, origin));
                assertEquals("src/header.h", origin.fragment().orElseThrow().source().name());
            }
        }
    }

    @Test
    void fixtureUsesArgumentTokenLineAndDoesNotExpandStringizedArgument() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("""
                #define VALUE(x) x
                #define STRINGIZE(x) #x
                int f() { log(__FILE__); log(STRINGIZE(__LINE__)); return VALUE(
                    __LINE__); }
                """));
            assertEquals(List.of(4), LineMappingTest.integers(graph));
            assertEquals(List.of("", "__LINE__"), strings(graph));
        }
    }

    @Test
    void decodesFilenameAndPreservesEscapedSpellingAtTheToken() {
        final String name = "path" + (char) 92 + "file" + (char) 34;
        final String slash = String.valueOf((char) 92);
        final String spelling = "\"" + name.replace(slash, slash.repeat(2)).replace("\"", slash + "\"") + "\"";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("#line 100 " + spelling + "\nvoid f() { log(__FILE__); }"));
            assertEquals(List.of(name), strings(graph));
            final var expansion = graph.nodes().stream().filter(n -> n.type() == MacroOrigin.MacroExpansion.TYPE)
                .findFirst().orElseThrow();
            assertEquals(spelling, named(graph, target(graph, expansion, Relation.HAS_MACRO_TOKEN)));
            assertEquals(2, expansion.fragment().orElseThrow().begin().line());
        }
    }

    static List<String> strings(final Graph graph) {
        return graph.nodes().stream().filter(StringLiteral.class::isInstance).map(StringLiteral.class::cast)
            .map(StringLiteral::value).sorted().toList();
    }

    private static Node target(final Graph graph, final Node from, final Relation relation) {
        return graph.edges(from).stream().filter(e -> e.relation() == relation).map(e -> e.node()).findFirst().orElseThrow();
    }

    private static String named(final Graph graph, final Node node) {
        return graph.property(node, Properties.NAME).orElseThrow();
    }
}
