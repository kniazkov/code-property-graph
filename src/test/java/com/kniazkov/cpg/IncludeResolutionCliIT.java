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
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

class IncludeResolutionCliIT extends CliTestSupport {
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
}
