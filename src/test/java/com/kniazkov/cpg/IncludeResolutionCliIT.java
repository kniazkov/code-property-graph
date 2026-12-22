/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

class IncludeResolutionCliIT extends CliTestSupport {
    @Test
    void cliReadsOnlyExplicitlySuppliedStandardAndDistinctAlphabeticHeaders() throws Exception {
        final var sdk = Files.createDirectory(temp.resolve("sdk"));
        Files.writeString(sdk.resolve("cassert"), "int assertion();");
        Files.writeString(sdk.resolve("alpha.h"), "#define ALPHA 2\n");
        Files.writeString(sdk.resolve("beta.h"), "#define BETA 5\n");
        Files.writeString(temp.resolve("main.cpp"), """
            #include <cassert>
            #include "alpha.h"
            #include "beta.h"
            int value() { return ALPHA + BETA; }
            """);
        final var result = run("--language", "cpp03", "-Isdk", "main.cpp", "--json", "provided.json");
        assertEquals(0, result.status(), result.error());
        assertTrue(result.error().isEmpty(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("provided.json")));
        final var includes = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
            .map(DirectiveOccurrence.class::cast).filter(d -> d.outcome() == DirectiveOccurrence.Outcome.INCLUDE_RESOLVED)
            .sorted(Comparator.comparingInt(d -> d.range().begin().line())).toList();
        assertEquals(List.of("<cassert>", "\"alpha.h\"", "\"beta.h\""),
            includes.stream().map(d -> graph.property(d, DirectiveOccurrence.INCLUDE_SPELLING).orElseThrow()).toList());
        assertEquals(3, includes.stream().map(d -> graph.property(d, DirectiveOccurrence.INCLUDE_SOURCE_IDENTITY)
            .orElseThrow()).distinct().count());
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of("assertion", "value"), functions.stream().map(f -> f.name()).toList());
        assertTrue(graph.edges(functions.getFirst()).stream().anyMatch(edge ->
            edge.relation() == Relation.FROM_INCLUDE && edge.node() == includes.getFirst()));
    }

    @Test
    void cliPreservesConditionUncertaintyInPartialJson() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #include "config.h"
            #ifdef USE_DMA
            int dma();
            #else
            int cpu();
            #endif
            """);
        assertEquals(1, run("--language", "cpp03", "main.cpp", "--json", "partial.json").status());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("partial.json")));
        assertEquals(List.of("cpu"), ((TranslationUnit) partial.root()).functions().stream().map(f -> f.name()).toList());
        assertEquals(1, partial.nodes().stream()
            .filter(n -> partial.property(n, DirectiveOccurrence.BRANCH_MAY_CHANGE).orElse(false)).count());
        assertEquals(true, partial.property(((TranslationUnit) partial.root()).functions().getFirst(),
            com.kniazkov.cpg.tree.Properties.MAY_BE_ABSENT).orElseThrow());
        Files.writeString(temp.resolve("config.h"), "#define USE_DMA 1");
        assertEquals(0, run("--language", "cpp03", "main.cpp", "--json", "complete.json").status());
        final var complete = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("complete.json")));
        assertEquals(List.of("dma"), ((TranslationUnit) complete.root()).functions().stream().map(f -> f.name()).toList());
        assertTrue(complete.nodes().stream().noneMatch(n -> complete.property(n, DirectiveOccurrence.BRANCH_MAY_CHANGE).isPresent()));
    }

    @Test
    void missingAngleHeadersUseExactNamesAndDoNotBlockSuccessfulExport() throws Exception {
        Files.createDirectory(temp.resolve("sdk"));
        Files.writeString(temp.resolve("main.cpp"), """
            #include <vector>
            #include <stdlib.h>
            #define H <sdk/tile.h>
            #include H
            #include <sdk/empty.h>
            int twice(int x) { return x + x; }
            """);
        final var required = run("--language", "cpp03", "-I.", "main.cpp", "--json", "required.json", "--svg", "required.svg");
        assertEquals(1, required.status());
        assertTrue(required.error().contains("INFO preprocessing.includeMissingAllowed vector"));
        assertTrue(required.error().contains("ERROR preprocessing.includeNotFound sdk/tile.h"));
        assertTrue(Files.size(temp.resolve("required.svg")) > 0);

        final var allowed = run("--language", "cpp03", "-I.", "--allow-missing-header", "sdk/tile.h",
            "--allow-missing-header", "sdk/empty.h", "main.cpp", "--json", "allowed.json", "--svg", "allowed.svg");
        assertEquals(0, allowed.status(), allowed.error());
        assertTrue(Files.size(temp.resolve("allowed.svg")) > 0);
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("allowed.json")));
        assertEquals(List.of("<vector>", "<stdlib.h>", "<sdk/tile.h>", "<sdk/empty.h>"), graph.nodes().stream()
            .filter(DirectiveOccurrence.class::isInstance).map(DirectiveOccurrence.class::cast)
            .filter(d -> d.outcome() == DirectiveOccurrence.Outcome.INCLUDE_MISSING_ALLOWED)
            .sorted(Comparator.comparingInt(d -> d.range().begin().line()))
            .map(DirectiveOccurrence::includeHeaderSpelling).toList());

        Files.writeString(temp.resolve("sdk/tile.h"), "int sdk_read(int x);");
        Files.writeString(temp.resolve("sdk/empty.h"), "");
        assertEquals(0, run("--language", "cpp03", "-I.", "--allow-missing-header", "sdk/tile.h",
            "main.cpp", "--json", "present.json").status());
        final var present = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("present.json")));
        assertEquals(List.of("sdk_read", "twice"), ((TranslationUnit) present.root()).functions().stream().map(f -> f.name()).toList());
        assertEquals(2, present.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
            .map(DirectiveOccurrence.class::cast).filter(d -> d.outcome() == DirectiveOccurrence.Outcome.INCLUDE_RESOLVED).count());
    }

    @Test
    void zeroDepthKeepsComputedSpellingWithoutResolvingHeaders() throws Exception {
        Files.writeString(temp.resolve("tile.h"), "#define H \"other.h\"\nint from_header();");
        Files.writeString(temp.resolve("main.cpp"), """
            #define NAME "tile.h"
            #include NAME
            #include <vector>
            #include H
            #if 0
            #include "unused.h"
            #endif
            #if defined(ENABLE) && !defined(UNUSED)
            int twice(int x) { return x + x; }
            #endif
            """);
        final var result = run("--language", "cpp03", "--max-include-depth", "0", "-DENABLE=1", "-DUNUSED=1", "-UUNUSED",
            "-Imissing", "main.cpp", "--json", "zero.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("zero.json")));
        assertEquals(List.of("twice"), ((TranslationUnit) graph.root()).functions().stream().map(f -> f.name()).toList());
        final var skipped = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
            .map(DirectiveOccurrence.class::cast)
            .filter(d -> d.outcome() == DirectiveOccurrence.Outcome.INCLUDE_SKIPPED_BY_CONFIGURATION)
            .sorted(Comparator.comparingInt(d -> d.range().begin().line())).toList();
        assertEquals(3, skipped.size());
        assertEquals("\"tile.h\"", skipped.get(0).includeHeaderSpelling());
        assertEquals("<vector>", skipped.get(1).includeHeaderSpelling());
        assertEquals(null, skipped.get(2).includeHeaderSpelling());
        assertEquals(List.of("NAME", "<vector>", "H"), skipped.stream().map(DirectiveOccurrence::includeWrittenSpelling).toList());
        assertTrue(graph.edges(skipped.getFirst()).stream().anyMatch(edge -> edge.relation() == Relation.HAS_MACRO_EXPANSION));
        assertTrue(graph.edges(graph.root()).stream().anyMatch(edge -> edge.relation() == Relation.HAS_INACTIVE_CODE));
        final var function = ((TranslationUnit) graph.root()).functions().getFirst();
        assertEquals(2, graph.incoming(function.parameters().getFirst(), Relation.REFERS_TO).size());

        Files.writeString(temp.resolve("positive.cpp"), "#include \"tile.h\"\nint tail();");
        assertEquals(0, run("--language", "cpp03", "--max-include-depth", "1", "positive.cpp", "--json", "one.json").status());
        final var one = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("one.json")));
        assertEquals(List.of("from_header", "tail"), ((TranslationUnit) one.root()).functions().stream().map(f -> f.name()).toList());

        Files.writeString(temp.resolve("broken.cpp"), "#include\nint broken(int x) { return x + ; }\nint tail();");
        final var broken = run("--language", "cpp03", "--max-include-depth", "0", "broken.cpp", "--json", "broken.json");
        assertEquals(1, broken.status());
        assertTrue(broken.error().contains("preprocessing.invalidInclude"));
        assertTrue(broken.error().contains(":2:"));
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("broken.json")));
        assertEquals("tail", ((TranslationUnit) partial.root()).functions().getLast().name());
    }

    @Test
    void configuredDepthPreservesPartialGraphAndReportsFullChain() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), "#include \"a.h\"\n#include \"other.h\"\nint tail();");
        Files.writeString(temp.resolve("a.h"), "#include \"b.h\"\nint a();");
        Files.writeString(temp.resolve("b.h"), "#pragma once\n#include \"b.h\"\n#include \"c.h\"\nint b();");
        Files.writeString(temp.resolve("c.h"), "int c();");
        Files.writeString(temp.resolve("other.h"), "int other();");
        final var limited = run("--language", "cpp03", "--max-include-depth", "2", "main.cpp", "--json", "limited.json");
        assertEquals(1, limited.status());
        assertTrue(limited.error().contains("includeDepthExceeded c.h, 2, main.cpp → a.h → b.h → c.h"));
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("limited.json")));
        assertEquals(List.of("b", "a", "other", "tail"), ((TranslationUnit) graph.root()).functions().stream()
            .map(function -> function.name()).toList());
        assertEquals(1, graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
            .map(DirectiveOccurrence.class::cast)
            .filter(d -> d.outcome() == DirectiveOccurrence.Outcome.INCLUDE_SKIPPED_PRAGMA_ONCE).count());
        assertEquals(0, run("--language", "cpp03", "--max-include-depth", "3", "main.cpp").status());
        for (final String bad : List.of("-1", "not-a-number")) {
            final var rejected = run("--language", "cpp03", "--max-include-depth", bad, "main.cpp");
            assertEquals(2, rejected.status());
            assertTrue(rejected.error().contains("--max-include-depth requires a non-negative integer"));
        }
    }

    @Test
    void cliPreservesOnceSuppressionAndIgnoredPragmas() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #include "left.h"
            #include "right.h"
            int tail() { return tile_size(); }
            """);
        Files.writeString(temp.resolve("left.h"), "#include \"common.h\"\n");
        Files.writeString(temp.resolve("right.h"), "#include <common.h>\n");
        Files.writeString(temp.resolve("common.h"), """
            #pragma once
            #include "common.h"
            int tile_size();
            #pragma vendor_hint
            #if 0
            #pragma once extra
            #endif
            """);
        final var result = run("--language", "cpp03", "-I.", "main.cpp", "--json", "once.json");
        assertEquals(0, result.status());
        assertTrue(!result.error().contains("invalidPragmaOnce"));
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("once.json")));
        assertEquals(List.of("tile_size", "tail"), ((TranslationUnit) graph.root()).functions().stream()
            .map(function -> function.name()).toList());
        final var functions = ((TranslationUnit) graph.root()).functions();
        final var call = ((Return) functions.getLast().body().statements().getFirst()).expression().orElseThrow();
        assertEquals(List.of(functions.getFirst()), graph.edges(call).stream()
            .filter(edge -> edge.relation() == Relation.CALLS).map(edge -> edge.node()).toList());
        final var directives = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
            .map(DirectiveOccurrence.class::cast).toList();
        assertEquals(2, directives.stream().filter(d ->
            d.outcome() == DirectiveOccurrence.Outcome.INCLUDE_SKIPPED_PRAGMA_ONCE).count());
        assertEquals(1, directives.stream().filter(d -> d.outcome() == DirectiveOccurrence.Outcome.IGNORED_PRAGMA
            && "vendor_hint".equals(d.pragmaName()) && d.range().begin().line() == 4).count());
    }

    @Test
    void cliFallsBackOnMissingLocalCandidateAndKeepsDirectiveDiagnostics() throws Exception {
        Files.createDirectory(temp.resolve("src"));
        Files.createDirectory(temp.resolve("sdk"));
        Files.writeString(temp.resolve("sdk/tile.h"), "int fromHeader();");
        Files.writeString(temp.resolve("src/good.cpp"), "#include \"tile.h\"\nint tail();");
        assertEquals(0, run("--language", "cpp03", "-Isdk", "src/good.cpp", "--json", "good.json").status());
        Files.writeString(temp.resolve("src/mixed.cpp"), "#include <tile.h>\n#include <missing.h>\nint tail();");
        final var mixed = run("--language", "cpp03", "-Isdk", "src/mixed.cpp", "--json", "mixed.json");
        assertEquals(1, mixed.status());
        assertTrue(mixed.error().contains(":2:1: ERROR preprocessing.includeNotFound missing.h"));

        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("mixed.json")));
        final var directives = graph.edges(graph.root()).stream().filter(edge -> edge.relation() == Relation.HAS_DIRECTIVE)
            .map(edge -> (DirectiveOccurrence) edge.node())
            .sorted(Comparator.comparingInt(directive -> directive.range().begin().line())).toList();
        assertEquals(List.of(DirectiveOccurrence.Outcome.INCLUDE_RESOLVED, DirectiveOccurrence.Outcome.INCLUDE_FAILED),
            directives.stream().map(DirectiveOccurrence::outcome).toList());
        assertEquals("sdk/tile.h", directives.getFirst().resolvedIncludeName());
        assertEquals(List.of("fromHeader", "tail"), ((TranslationUnit) graph.root()).functions().stream()
            .map(function -> function.name()).toList());
        assertEquals("sdk/tile.h", ((TranslationUnit) graph.root()).functions().getFirst()
            .fragment().orElseThrow().source().name());
        final var inserted = ((TranslationUnit) graph.root()).functions().getFirst();
        assertTrue(graph.edges(inserted).stream().anyMatch(edge ->
            edge.relation() == Relation.FROM_INCLUDE && edge.node() == directives.getFirst()));
        assertEquals(1, graph.property(directives.getFirst(), DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow());
    }
    @Test
    void nonFileCandidatesAllowFallbackButTopLevelFailuresExitTwo() throws Exception {
        Files.createDirectories(temp.resolve("first/tile.h"));
        Files.createDirectory(temp.resolve("second"));
        Files.writeString(temp.resolve("second/tile.h"), "int helper();");
        Files.writeString(temp.resolve("blocked"), "");
        Files.writeString(temp.resolve("main.cpp"), "#include <tile.h>\nint tail();");
        assertEquals(0, run("--language", "cpp03", "-Ifirst", "-Iblocked/sub", "-Isecond", "main.cpp").status());
        assertEquals(1, run("--language", "cpp03", "-Iblocked/sub", "main.cpp").status());
        assertEquals(2, run("--language", "cpp03", "first/tile.h").status());
        assertEquals(2, run("--language", "cpp03", "-Isecond", "main.cpp", "--json", "first").status());
    }
    @Test
    void cliSharesIdentityThroughLinkButNotThroughEqualContents() throws Exception {
        final var main = temp.resolve("main.cpp");
        final var real = temp.resolve("alpha.h");
        final var linked = temp.resolve("alias.h");
        Files.writeString(real, "");
        Files.createSymbolicLink(linked, real.getFileName());
        Files.writeString(temp.resolve("beta.h"), "");
        Files.writeString(main, "#include \"alpha.h\"\n#include \"alias.h\"\n#include \"beta.h\"\nint tail();");
        assertEquals(Main.sourceIdentity(real, null), Main.sourceIdentity(linked, null));
        assertEquals(0, run("--language", "cpp03", "main.cpp", "--json", "identity.json").status());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("identity.json")));
        final var includes = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
            .map(DirectiveOccurrence.class::cast)
            .sorted(Comparator.comparingInt(d -> d.range().begin().line())).toList();
        final var identities = includes.stream().map(d ->
            graph.property(d, DirectiveOccurrence.INCLUDE_SOURCE_IDENTITY).orElseThrow()).toList();
        assertEquals(identities.get(0), identities.get(1));
        assertTrue(!identities.get(0).equals(identities.get(2)));
        assertEquals(List.of("alpha.h", "alias.h", "beta.h"), includes.stream().map(d ->
            graph.property(d, DirectiveOccurrence.INCLUDE_ENTRY_PATH).orElseThrow()).toList());
    }
    @Test
    void cliDoesNotImplicitlyOptIntoAbsoluteMappings() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), "#include <" + temp.resolve("sample.h") + ">\nint tail();");
        Files.writeString(temp.resolve("sample.h"), "int unwanted();");
        final var result = run("--language", "cpp03", "main.cpp", "--json", "absolute.json");
        assertEquals(1, result.status());
        assertTrue(result.error().contains("preprocessing.invalidInclude"));
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("absolute.json")));
        assertEquals(List.of("tail"), ((TranslationUnit) graph.root()).functions().stream()
            .map(function -> function.name()).toList());
    }
    @Test
    void cliRescansComputedHeaderBeforeLiteralConcatenation() throws Exception {
        Files.writeString(temp.resolve("tile.h"), "int included();");
        Files.writeString(temp.resolve("main.cpp"), """
            #define NAME "tile.h"
            #define BAD "tile" ".h"
            #include NAME
            #include BAD
            int tail();
            """);
        final var result = run("--language", "cpp03", "main.cpp", "--json", "computed.json");
        assertEquals(1, result.status());
        assertTrue(result.error().contains(":4:1: ERROR preprocessing.invalidInclude"));
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("computed.json")));
        assertEquals(List.of("included", "tail"), ((TranslationUnit) graph.root()).functions().stream()
            .map(function -> function.name()).toList());
        final var resolved = graph.nodes().stream().filter(n -> n instanceof DirectiveOccurrence d
            && "tile.h".equals(d.resolvedIncludeName())).findFirst().orElseThrow();
        assertEquals("NAME", graph.property(resolved, DirectiveOccurrence.INCLUDE_SPELLING).orElseThrow());
        assertTrue(graph.edges(resolved).stream().anyMatch(edge -> edge.relation() == Relation.HAS_MACRO_EXPANSION));
    }
}
