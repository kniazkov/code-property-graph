/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppTopLevelRecoveryIT extends CliTestSupport {
    @Test
    void cliReturnsErrorAndWritesPartialOrderedGraph() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/recover-top-level.cpp"), temp.resolve("recover.cpp"));
        final var result = run("--language", "cpp03", "recover.cpp", "--json", "recover.json");
        assertEquals(1, result.status(), result.error());
        assertEquals("recover.cpp:1:10: ERROR expectedToken type name, SEMICOLON", result.error().strip());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("recover.json")));
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        assertEquals(2, unit.declarations().size());
        final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().getFirst());
        assertEquals(0, error.fragment().orElseThrow().begin().offset());
        assertEquals(10, error.fragment().orElseThrow().end().offset());
        assertEquals(9, error.diagnosticFragment().orElseThrow().begin().offset());
        assertEquals(10, error.diagnosticFragment().orElseThrow().end().offset());
        assertEquals(List.of("type name", "SEMICOLON"), error.parameters());
        assertEquals(1, DiagnosticCollector.collect(graph).size());
        final var next = unit.functions().getFirst();
        assertSame(next, unit.declarations().getLast());
        assertEquals("next", next.name());
        final var returned = assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
            next.body().statements().getFirst()).expression().orElseThrow());
        assertEquals(9, returned.value());
    }
}
