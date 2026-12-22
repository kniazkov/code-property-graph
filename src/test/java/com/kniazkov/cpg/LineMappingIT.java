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
        assertTrue(result.error().contains("main.cpp:3:1: ERROR preprocessing.invalidLineNumber 0"));
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("line.json")));
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of(2, 4, 6, 7), functions.stream().map(n -> n.fragment().orElseThrow().begin().line()).toList());
        assertEquals(List.of(10, 12, 32767, 32768), functions.stream()
            .map(n -> PresumedLocations.fragment(graph, n).orElseThrow().begin().line()).toList());
    }
}
