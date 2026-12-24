/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AsmDeclaration;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppAsmDeclarationIT extends CliTestSupport {
    @Test
    void packagedCliPreservesOperandAndRecoversMissingParen() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/asm.cpp"), temp.resolve("asm.cpp"));
        final var result = run("--language", "cpp03", "asm.cpp", "--json", "asm.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("asm.json")));
        final var unit = (TranslationUnit) graph.root();
        final var asm = assertInstanceOf(AsmDeclaration.class, unit.declarations().getFirst());
        assertEquals("nop", asm.operand().value());
        assertEquals("tail", unit.functions().getFirst().name());
        assertTrue(graph.edges(asm).stream().noneMatch(edge -> edge.relation() == Relation.CALLS));

        Files.writeString(temp.resolve("bad.cpp"), "asm(\"nop\"; int tail();");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var root = (TranslationUnit) partial.root();
        final var error = assertInstanceOf(ErrorDeclaration.class, root.declarations().getFirst());
        assertEquals("expectedToken", error.code());
        assertEquals(9, error.diagnosticFragment().orElseThrow().begin().offset());
        assertEquals("tail", root.functions().getFirst().name());
        assertEquals(1, DiagnosticCollector.collect(partial).size());
    }
}
