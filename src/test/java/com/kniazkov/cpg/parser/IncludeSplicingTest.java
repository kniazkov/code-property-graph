/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.analysis.AnalysisPipeline;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class IncludeSplicingTest {
    @org.junit.jupiter.api.Nested
    @com.kniazkov.cpg.coverage.Statement(corpus = "cpp/03", id = "16.2/6", title = "Nested Inclusion")
    class NestedInclusion {
        @Test
        void nestedHeaderSuppliesMacroAtTheInclusiveLimit() throws Exception {
            final var sources = SourceProvider.inMemory(Map.of(
                "a.h", "#include \"b.h\"", "b.h", "#define NESTED 6"));
            try (var parser = parser(sources)) {
                final var input = new StringSource("main.cpp", "#include \"a.h\"\nint value() { return NESTED; }");
                final var limit = new TranslationUnitOptions(Path.of(""), List.of(), List.of(), Map.of(), 2);
                final var graph = parser.parse(input, limit);
                final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                final var value = ((Return) function.body().statements().getFirst()).expression().orElseThrow();
                assertEquals(6, ((IntegerLiteral) value).value());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertEquals(256, TranslationUnitOptions.DEFAULT.maxIncludeDepth());
                org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                    () -> new TranslationUnitOptions(Path.of(""), List.of(), List.of(), Map.of(), -1));
            }
        }
    }

    @Test
    void marksOnlyExaminedValidConditionsThatDependOnSkippedHeaders() throws Exception {
        final var text = """
            #ifdef BEFORE
            #endif
            #undef EARLY
            #include "missing.h"
            #ifdef EARLY
            #endif
            #ifndef UNKNOWN
            #endif
            #undef STABLE
            #ifdef STABLE
            #endif
            #define LOCAL 1
            #if LOCAL
            #elif NEVER
            #endif
            #define ALIAS UNKNOWN
            #if ALIAS + defined(ANOTHER)
            #elif defined(MORE)
            #endif
            #if 1
            #endif
            #if 1 +
            #endif
            """;
        try (var parser = parser(SourceProvider.inMemory(Map.of()))) {
            final var graph = parser.parse(new StringSource("main.cpp", text));
            final var copy = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(graph));
            assertEquals(List.of(5, 7, 17, 18), uncertainLines(graph));
            assertEquals(uncertainLines(graph), uncertainLines(copy));
            assertEquals(List.of(22), copy.nodes().stream()
                .filter(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::isInstance)
                .filter(node -> copy.property(node, com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.INVALID_CONDITION).orElse(false))
                .map(node -> node.fragment().orElseThrow().begin().line()).toList());
            final var project = parser.parseProjectUnits(List.of(
                new Parser.ProjectInput(new StringSource("first.cpp", "#include \"missing.h\"\n#ifdef FLAG\n#endif"),
                    TranslationUnitOptions.DEFAULT),
                new Parser.ProjectInput(new StringSource("other.cpp", "#ifdef FLAG\n#endif"), TranslationUnitOptions.DEFAULT)));
            assertEquals(List.of(2), uncertainLines(project));
        }
    }

    @Test
    void zeroDepthAndAllowedMissingAffectConditionsButPragmaOnceDoesNot() {
        final var stored = SourceProvider.inMemory(Map.of("config.h", "#pragma once\n#define USE_DMA 1"));
        try (var parser = parser(stored)) {
            final var text = new StringSource("main.cpp", """
                #if 0
                #include "unused.h"
                #ifdef HIDDEN
                #endif
                #endif
                #include "config.h"
                #include "config.h"
                #ifdef USE_DMA
                int dma();
                #else
                int cpu();
                #endif
                """);
            final var normal = parser.parse(text);
            assertEquals(List.of("dma"), functions(normal));
            assertTrue(uncertainLines(normal).isEmpty());
            final var zero = new TranslationUnitOptions(Path.of(""), List.of(), List.of(), Map.of(), 0);
            final var partial = parser.parse(text, zero);
            assertEquals(List.of("cpu"), functions(partial));
            assertEquals(List.of(8), uncertainLines(partial));
            assertEquals(List.of(2), uncertainLines(parser.parse("#include <vector>\n#if MISSING\n#endif")));
        }
    }

    @Test
    void providerErrorAndPositiveDepthCutoffCanChangeLaterSelection() {
        final var stored = SourceProvider.inMemory(Map.of("a.h", "#include \"b.h\""));
        try (var parser = parser(path -> {
            if (path.equals("blocked.h")) {
                throw new java.io.IOException("Synthetic read failure");
            }
            return stored.read(path);
        })) {
            final var limited = new TranslationUnitOptions(Path.of(""), List.of(), List.of(), Map.of(), 1);
            final var depth = parser.parse(new StringSource("main.cpp", "#include \"a.h\"\n#if FROM_HEADER\n#endif"), limited);
            assertEquals(List.of(2), uncertainLines(depth));
            assertEquals("preprocessing.includeDepthExceeded", DiagnosticCollector.collect(depth).getFirst().code());
            final var read = parser.parse(new StringSource("main.cpp", "#include \"blocked.h\"\n#if FROM_HEADER\n#endif"));
            assertEquals(List.of(2), uncertainLines(read));
            assertEquals("preprocessing.includeReadFailed", DiagnosticCollector.collect(read).getFirst().code());
        }
    }

    @Test
    void aDifferentBranchCouldExecuteAnOtherwiseInactiveMacroWrite() {
        try (var parser = parser(SourceProvider.inMemory(Map.of()))) {
            final var graph = parser.parse(new StringSource("main.cpp", """
                #include "missing.h"
                #undef TARGET
                #if FLAG
                #define TARGET 1
                #endif
                #ifdef TARGET
                #endif
                """));
            assertEquals(List.of(3, 6), uncertainLines(graph));
        }
    }

    private static List<Integer> uncertainLines(final Graph graph) {
        return graph.nodes().stream()
            .filter(node -> graph.property(node, com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.BRANCH_MAY_CHANGE).orElse(false))
            .map(node -> node.fragment().orElseThrow().begin().line()).sorted().toList();
    }

    @Test
    void zeroDepthMakesNoProviderCallsEvenForConfiguredSearchPaths() {
        try (var parser = parser(path -> {
            throw new AssertionError("Zero depth must not read: " + path);
        })) {
            final var options = new TranslationUnitOptions(Path.of(""), List.of(Path.of("not-accessible")),
                List.of(TranslationUnitOptions.MacroOperation.define("VALUE=6")), Map.of(), 0);
            final var root = new StringSource("main.cpp", "#include <tile.h>\n#include H\nint f() { return VALUE; }");
            final var graph = parser.parse(root, options);
            assertEquals(List.of("f"), functions(graph));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void mutualCycleReportsRepeatedNamesInEachIndependentUnit() throws Exception {
        final var seen = java.util.Collections.synchronizedList(new ArrayList<String>());
        final var stored = SourceProvider.inMemory(Map.of(
            "a.h", "#include \"b.h\"\nint a();",
            "b.h", "#include \"a.h\"\nint b();"));
        try (var parser = parser(path -> {
            seen.add(path);
            return stored.read(path);
        })) {
            final String input = "#if 0\n#include \"unused.h\"\n#endif\n#include \"a.h\"\nint tail();";
            final var limit = new TranslationUnitOptions(Path.of(""), List.of(), List.of(), Map.of(), 2);
            final var original = parser.parseProjectUnits(List.of(
                new Parser.ProjectInput(new StringSource("one.cpp", input), limit),
                new Parser.ProjectInput(new StringSource("two.cpp", input), limit)));
            final var copy = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            final var project = (com.kniazkov.cpg.tree.Project) copy.root();
            for (final var unit : project.translationUnits()) {
                assertEquals(List.of("b", "a", "tail"), unit.functions().stream().map(f -> f.name()).toList());
            }
            assertEquals(List.of("a.h", "a.h", "b.h", "b.h"), seen.stream().sorted().toList());
            final var errors = DiagnosticCollector.collect(copy);
            assertEquals(2, errors.size());
            assertTrue(errors.stream().allMatch(d -> d.fragment().orElseThrow().source().name().equals("b.h")
                && d.fragment().orElseThrow().begin().line() == 1));
            assertEquals(List.of("one.cpp → a.h → b.h → a.h", "two.cpp → a.h → b.h → a.h"),
                errors.stream().map(d -> d.parameters().getLast()).sorted().toList());
        }
    }

    @Test
    void ordinaryIncludeGuardTerminatesWithoutExceedingConfiguredDepth() {
        final var stored = SourceProvider.inMemory(Map.of(
            "a.h", "#ifndef A_H\n#define A_H\n#include \"b.h\"\nint a();\n#endif",
            "b.h", "#include \"a.h\"\nint b();"));
        try (var parser = parser(stored)) {
            final var limit = new TranslationUnitOptions(Path.of(""), List.of(), List.of(), Map.of(), 3);
            final var graph = parser.parse(new StringSource("main.cpp", "#include \"a.h\"\nint tail();"), limit);
            assertEquals(List.of("b", "a", "tail"), functions(graph));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void nestedAndRepeatedHeadersShareMacrosButKeepDistinctPhysicalOccurrences() throws Exception {
        final var stored = SourceProvider.inMemory(Map.of(
            "src/kernel.cpp", """
                #define WIDTH 16
                #define ITEM first
                #include <sdk/tile.h>
                #define ITEM second
                #include <sdk/tile.h>
                #ifdef ITEM
                #error shouldHaveBeenRemoved
                #endif
                int width() { return TILE_SIZE; }
                int tail();
                """,
            "vendor/sdk/tile.h", """
                #include "config.h"
                int ITEM();
                #undef ITEM
                """,
            "vendor/sdk/config.h", "#define TILE_SIZE WIDTH\n",
            "src/config.h", "#define TILE_SIZE 7\n"));
        final var reads = new ArrayList<String>();
        final var snapshots = new ArrayList<String>();
        final var configuration = ParserConfiguration.builder(Language.CPP03).sourceProvider(path -> {
            reads.add(path);
            return stored.read(path);
        }).maxWorkers(1).build();
        try (var parser = new Parser(configuration, AnalysisPipeline.forLanguage(Language.CPP03),
            ignored -> { }, source -> {
                snapshots.add(source.name());
                return CppPreprocessor.snapshot(source);
            })) {
            final var graph = parser.parsePath("src/kernel.cpp", options("vendor"));
            assertEquals(List.of("src/kernel.cpp", "vendor/sdk/tile.h", "vendor/sdk/config.h", "vendor/sdk/tile.h",
                "vendor/sdk/config.h"), reads);
            assertEquals(List.of("src/kernel.cpp", "vendor/sdk/tile.h", "vendor/sdk/config.h"), snapshots);
            assertEquals(List.of("first", "second", "width", "tail"), functions(graph));
            final var unit = (TranslationUnit) graph.root();
            final var a = unit.functions().get(0).fragment().orElseThrow();
            final var b = unit.functions().get(1).fragment().orElseThrow();
            assertEquals("vendor/sdk/tile.h", a.source().name());
            assertEquals(a.source().name(), b.source().name());
            assertEquals(a.begin(), b.begin());
            assertNotSame(a.source(), b.source());
            final var returning = (Return) unit.functions().get(2).body().statements().getFirst();
            assertEquals(16, ((IntegerLiteral) returning.expression().orElseThrow()).value());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void headerConditionErrorsCannotModifyParentGroupAndMissingIncludeRecovers() {
        final var stored = SourceProvider.inMemory(Map.of(
            "src/stray.h", "#endif\nint stray();\n",
            "src/open.h", "#if 1\nint open();\n"));
        final var code = new StringSource("src/main.cpp", """
            #if 1
            #include "stray.h"
            #include "open.h"
            #include "missing.h"
            int selected();
            #else
            int wrong();
            #endif
            int tail();
            """);
        try (var parser = parser(stored)) {
            final var graph = parser.parse(code);
            assertEquals(List.of("stray", "open", "selected", "tail"), functions(graph));
            final var diagnostics = DiagnosticCollector.collect(graph);
            assertEquals(List.of("preprocessing.includeNotFound", "preprocessing.unclosedConditional",
                "preprocessing.unexpectedConditional"), diagnostics.stream().map(item -> item.code()).sorted().toList());
            assertEquals(List.of("src/main.cpp", "src/open.h", "src/stray.h"), diagnostics.stream()
                .map(item -> item.fragment().orElseThrow().source().name()).sorted().toList());
        }
    }

    @Test
    void fixedDepthStopsBeforeAnotherProviderReadAndRetainsMainTail() {
        final var reads = new AtomicInteger();
        final var repeated = new StringSource("virtual/loop.h", "#include \"loop.h\"\n");
        try (var parser = parser(path -> {
            assertEquals(repeated.name(), path);
            reads.incrementAndGet();
            return Optional.of(repeated);
        })) {
            final var graph = parser.parse(new StringSource("virtual/main.cpp", "#include \"loop.h\"\nint tail();"));
            assertEquals(256, reads.get());
            assertEquals(List.of("tail"), functions(graph));
            final var error = DiagnosticCollector.collect(graph).getFirst();
            assertEquals("preprocessing.includeDepthExceeded", error.code());
            assertEquals("virtual/loop.h", error.fragment().orElseThrow().source().name());
        }
    }

    @Test
    void ownStandardHeaderNameUsesConfiguredDirectoriesInOrder() {
        final var stored = SourceProvider.inMemory(Map.of(
            "first/stdlib.h", "int first();", "second/stdlib.h", "int second();"));
        try (var parser = parser(stored)) {
            final var source = new StringSource("src/main.cpp", "#include <stdlib.h>\nint tail();");
            assertEquals(List.of("first", "tail"), functions(parser.parse(source, options("first", "second"))));
            assertEquals(List.of("second", "tail"), functions(parser.parse(source, options("second", "first"))));
        }
    }

    private static List<String> functions(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().stream().map(function -> function.name()).toList();
    }

    private static Parser parser(final SourceProvider provider) {
        return new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).maxWorkers(1).build());
    }

    private static TranslationUnitOptions options(final String... directories) {
        return new TranslationUnitOptions(Path.of(""), List.of(directories).stream().map(Path::of).toList(), List.of());
    }
}
