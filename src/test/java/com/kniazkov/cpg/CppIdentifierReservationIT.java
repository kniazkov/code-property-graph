/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.IdentifierReservation;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppIdentifierReservationIT extends CliTestSupport {

    @Test
    void packagedCliReportsReservationWithoutRejectingEitherIdentifier() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/reserved-identifiers.cpp"), temp.resolve("names.cpp"));
        final var result = run("--language", "cpp03", "names.cpp", "--json", "names.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("names.json")));
        final var unit = (TranslationUnit) graph.root();
        final var global = assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst();
        final var local = assertInstanceOf(Declaration.class, unit.functions().getFirst().body().statements().getFirst()).declarators().getFirst();
        assertEquals("_local", global.name());
        assertEquals("_value", local.name());
        assertEquals(IdentifierReservation.RESERVED_IN_GLOBAL_NAMESPACE, graph.identifierReservation(global).orElseThrow());
        assertEquals(IdentifierReservation.NOT_RESERVED_BY_SPELLING, graph.identifierReservation(local).orElseThrow());
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());

        Files.writeString(temp.resolve("macro.cpp"), "#define __LINE__ 9\nint f(){return __LINE__;}");
        final var invalid = run("--language", "cpp03", "macro.cpp", "--json", "macro.json");
        assertEquals(1, invalid.status(), invalid.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("macro.json")));
        final var reports = DiagnosticCollector.collect(partial);
        assertEquals(1, reports.size());
        assertEquals("preprocessing.protectedMacro", reports.getFirst().code());
        assertEquals(0, reports.getFirst().fragment().orElseThrow().begin().offset());
        assertEquals(IdentifierReservation.NOT_RESERVED_BY_SPELLING,
            partial.identifierReservation(((TranslationUnit) partial.root()).functions().getFirst()).orElseThrow());
    }
}
