/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LineMappingIT extends CliTestSupport {
    @Test
    void packagedCliPreservesGeneratedAndWrittenLongSpelling() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #if defined(__cplusplus) && __cplusplus == 199711L && __STDC__ == 1
            int version() { return __cplusplus; }
            int same() { return 199711L; }
            #else
            #error wrong profile
            #endif
            """);
        final var result = run("--language", "cpp03", "main.cpp", "--json", "profile.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("profile.json")));
        final var integers = graph.nodes().stream().filter(com.kniazkov.cpg.tree.IntegerLiteral.class::isInstance)
            .map(com.kniazkov.cpg.tree.IntegerLiteral.class::cast).toList();
        assertEquals(2, integers.size());
        assertTrue(integers.stream().allMatch(n -> n.value() == 199711 && graph.property(n,
            com.kniazkov.cpg.tree.IntegerLiteral.SPELLING).orElseThrow().equals("199711L")));
        assertTrue(integers.stream().anyMatch(n -> graph.edges(n).stream()
            .anyMatch(e -> e.relation() == com.kniazkov.cpg.graph.Relation.HAS_MACRO_EXPANSION)));
    }

    @Test
    void packagedCliExportsBuiltInUseAndDefinitionWithoutAFragment() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #define WHERE __LINE__
            int first() { log(__FILE__); return WHERE; }
            #line 52 "kernel.dsl"
            int second() { log(__FILE__); return WHERE; }
            """);
        final var result = run("--language", "cpp03", "main.cpp", "--json", "builtins.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("builtins.json")));
        assertEquals(List.of(2, 52), graph.nodes().stream().filter(com.kniazkov.cpg.tree.IntegerLiteral.class::isInstance)
            .map(com.kniazkov.cpg.tree.IntegerLiteral.class::cast).map(n -> n.value()).sorted().toList());
        assertEquals(List.of("kernel.dsl", "main.cpp"), graph.nodes().stream()
            .filter(com.kniazkov.cpg.tree.StringLiteral.class::isInstance)
            .map(com.kniazkov.cpg.tree.StringLiteral.class::cast).map(n -> n.value()).sorted().toList());
        final var definitions = graph.nodes().stream().filter(n -> graph.property(n,
            com.kniazkov.cpg.tree.cpp.MacroOrigin.MACRO_KIND).orElse("").equals("builtIn")).toList();
        assertEquals(2, definitions.size());
        assertTrue(definitions.stream().allMatch(n -> n.fragment().isEmpty()));
    }

    @Test
    void packagedCliRetainsComputedLineProvenanceAndThePreviousMapAfterOneError() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #define LOC 77 "generated.cpp"
            #define BAD 12 "a" "b"
            #line LOC
            int ok();
            #line BAD
            int after();
            """);
        final var result = run("--language", "cpp03", "main.cpp", "--json", "computed.json");
        assertEquals(1, result.status());
        assertEquals("generated.cpp:78:1 (physical main.cpp:5:1): ERROR preprocessing.invalidLineNumber BAD", result.error().strip());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("computed.json")));
        final var fs = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of(4, 6), fs.stream().map(f -> f.fragment().orElseThrow().begin().line()).toList());
        final var shown = fs.stream().map(f -> PresumedLocations.fragment(graph, f).orElseThrow()).toList();
        assertEquals(List.of(77, 79), shown.stream().map(f -> f.begin().line()).toList());
        assertEquals(List.of("generated.cpp", "generated.cpp"), shown.stream().map(f -> f.source().name()).toList());
        final var expanded = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::isInstance)
            .map(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::cast)
            .filter(d -> d.name().equals("line") && d.range().begin().line() == 3).findFirst().orElseThrow();
        final var expansion = graph.edges(expanded).stream()
            .filter(e -> e.relation() == com.kniazkov.cpg.graph.Relation.HAS_MACRO_EXPANSION).findFirst().orElseThrow().node();
        assertTrue(graph.edges(expansion).stream().anyMatch(e -> e.relation() == com.kniazkov.cpg.graph.Relation.HAS_MACRO_DEFINITION));
    }

    @Test
    void packagedCliPrintsPresumedAndPhysicalNamesOnceAndPersistsBoth() throws Exception {
        Files.createDirectory(temp.resolve("src"));
        Files.writeString(temp.resolve("src/main.cpp"), """
            #line 52 "kernel.dsl"
            #include "detail.h"
            #error here
            #line 70
            int tail();
            """);
        Files.writeString(temp.resolve("src/detail.h"), """
            #line 8 "detail.dsl"
            int detail();
            #error nested
            """);
        final var result = run("--language", "cpp03", "src/main.cpp", "--json", "named.json");
        assertEquals(1, result.status(), result.error());
        assertTrue(result.error().contains("kernel.dsl:53:1 (physical src/main.cpp:3:1): ERROR preprocessing.errorDirective here"));
        assertTrue(result.error().contains("detail.dsl:9:1 (physical src/detail.h:3:1): ERROR preprocessing.errorDirective nested"));
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("named.json")));
        final var fs = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of("src/detail.h", "src/main.cpp"), fs.stream()
            .map(f -> f.fragment().orElseThrow().source().name()).toList());
        final var presumed = fs.stream().map(f -> PresumedLocations.fragment(graph, f).orElseThrow()).toList();
        assertEquals(List.of("detail.dsl", "kernel.dsl"), presumed.stream().map(f -> f.source().name()).toList());
        assertEquals(List.of(8, 70), presumed.stream().map(f -> f.begin().line()).toList());
        final var reports = com.kniazkov.cpg.analysis.DiagnosticCollector.collect(graph);
        assertEquals(List.of("detail.dsl", "kernel.dsl"), reports.stream()
            .map(d -> PresumedLocations.fragment(graph, d).orElseThrow().source().name()).sorted().toList());

        Files.writeString(temp.resolve("src/plain.cpp"), "#line 2 \"src/plain.cpp\"\n#error same");
        final var unchanged = run("--language", "cpp03", "src/plain.cpp");
        assertEquals(1, unchanged.status());
        assertEquals("src/plain.cpp:2:1: ERROR preprocessing.errorDirective same", unchanged.error().strip());
    }

    @Test
    void packagedCliExportsPhysicalPositionsAndNumericLineMappings() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #line 010
            int ten();
            #line 0
            int twelve();
            #line 32767
            int edge();
            int next_line();
            """.stripTrailing());
        final var result = run("--language", "cpp03", "main.cpp", "--json", "line.json");
        assertEquals(1, result.status(), result.error());
        assertTrue(result.error().contains("main.cpp:11:1 (physical main.cpp:3:1): ERROR preprocessing.invalidLineNumber 0"));
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("line.json")));
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of(2, 4, 6, 7), functions.stream().map(n -> n.fragment().orElseThrow().begin().line()).toList());
        assertEquals(List.of(10, 12, 32767, 32768), functions.stream()
            .map(n -> PresumedLocations.fragment(graph, n).orElseThrow().begin().line()).toList());
    }
}
