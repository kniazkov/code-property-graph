/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppDeclarationKindIT extends CliTestSupport {

    @Test
    void packagedCliClassifiesOccurrencesAndLeavesRecoveredSlotUnknown() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/definition-occurrences.cpp"), temp.resolve("defs.cpp"));
        final var result = run("--language", "cpp03", "defs.cpp", "--json", "defs.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("defs.json")));
        final var unit = (TranslationUnit) graph.root();
        assertEquals(4, unit.declarations().size());
        final var first = assertInstanceOf(Declaration.class, unit.declarations().get(0)).declarators().getFirst();
        final var second = assertInstanceOf(Declaration.class, unit.declarations().get(1)).declarators().getFirst();
        assertEquals(List.of(DeclarationKind.DECLARATION_ONLY, DeclarationKind.DEFINITION,
            DeclarationKind.DECLARATION_ONLY, DeclarationKind.DEFINITION),
            List.of(first, second, unit.functions().getFirst(), unit.functions().getLast()).stream()
                .map(node -> graph.declarationKind(node).orElseThrow()).toList());

        Files.writeString(temp.resolve("bad.cpp"), "int a,,b; int f(){}");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var root = (TranslationUnit) partial.root();
        final var group = assertInstanceOf(Declaration.class, root.declarations().getFirst());
        final var error = assertInstanceOf(ErrorDeclarator.class, group.initDeclarators().get(1));
        assertEquals("expectedToken", error.code());
        assertEquals(6, error.diagnosticFragment().orElseThrow().begin().offset());
        assertEquals(7, error.diagnosticFragment().orElseThrow().end().offset());
        assertEquals(1, DiagnosticCollector.collect(partial).size());
        assertTrue(partial.declarationKind(error).isEmpty());
        for (final var item : group.declarators()) {
            assertEquals(DeclarationKind.DEFINITION, partial.declarationKind(item).orElseThrow());
        }
        assertEquals(DeclarationKind.DEFINITION, partial.declarationKind(root.functions().getFirst()).orElseThrow());
    }
}
