/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.tree.IntegerLiteral;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProtectedMacroIT extends CliTestSupport {
    @Test
    void validSettingsAndSourceWritesAreDiagnosedWhileJsonStillExports() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #define __cplusplus 1
            #undef __LINE__
            #define defined(x) 0
            #if defined(__cplusplus) && __cplusplus == 199711L
            int after() { return __LINE__; }
            #endif
            """);
        final var result = run("--language", "cpp03", "-D__cplusplus=1", "-U__LINE__", "main.cpp", "--json", "graph.json");
        assertEquals(1, result.status(), result.error());
        assertEquals(List.of("main.cpp:1:1: ERROR preprocessing.protectedMacro #define, __cplusplus",
            "main.cpp:2:1: ERROR preprocessing.protectedMacro #undef, __LINE__",
            "main.cpp:3:1: ERROR preprocessing.protectedMacro #define, defined",
            "ERROR preprocessing.protectedMacro -D, __cplusplus, 1",
            "ERROR preprocessing.protectedMacro -U, __LINE__, 2"), result.error().lines().toList());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("graph.json")));
        assertEquals(5, DiagnosticCollector.collect(graph).size());
        assertEquals(2, DiagnosticCollector.collect(graph).stream().filter(d -> d.fragment().isEmpty()).count());
        assertEquals(List.of(5), graph.nodes().stream().filter(IntegerLiteral.class::isInstance)
            .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
    }

    @Test
    void malformedFlagIsACommandErrorBeforeSourceResolution() throws Exception {
        final var result = run("--language", "cpp03", "-D__cplusplus?=1", "no-source.cpp", "--json", "no-graph.json");
        assertEquals(2, result.status());
        assertTrue(result.error().contains("Invalid macro name"), result.error());
        assertFalse(Files.exists(temp.resolve("no-graph.json")));
    }
}
