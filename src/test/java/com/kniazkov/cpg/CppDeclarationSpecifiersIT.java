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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppDeclarationSpecifiersIT extends CliTestSupport {

    @Test
    void packagedCliPreservesSharedSpecifiersAndExactRecoveryLocation() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/shared-specifiers.cpp"), temp.resolve("shared.cpp"));
        final var result = run("--language", "cpp03", "shared.cpp", "--json", "shared.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("shared.json")));
        final var unit = (TranslationUnit) graph.root();
        final var first = assertInstanceOf(Declaration.class, unit.declarations().getFirst());
        final var second = assertInstanceOf(Declaration.class, unit.declarations().getLast());
        assertEquals("static int", first.declSpecifierSpelling());
        assertEquals("extern int", second.declSpecifierSpelling());
        assertEquals(List.of("a", "b"), first.declarators().stream().map(node -> node.name()).toList());
        assertTrue(first.declarators().getFirst().initializer().isPresent());
        assertTrue(first.declarators().getLast().initializer().isEmpty());
        for (final var item : first.declarators()) {
            assertEquals("STATIC", graph.property(item, Properties.STORAGE_CLASS).orElseThrow());
            final var computed = assertInstanceOf(ComputedType.class, graph.edges(item).stream()
                .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
            assertEquals(ComputedType.Kind.INT, computed.kind());
        }
        assertEquals("EXTERN", graph.property(second.declarators().getFirst(), Properties.STORAGE_CLASS).orElseThrow());

        Files.writeString(temp.resolve("bad.cpp"), "static extern int bad; extern int good;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var recovered = (TranslationUnit) partial.root();
        final var error = assertInstanceOf(ErrorDeclaration.class, recovered.declarations().getFirst());
        assertEquals("syntax.invalidDeclarationSpecifiers", error.code());
        assertEquals(List.of("static extern int", "multipleStorageClasses"), error.parameters());
        assertEquals(0, error.diagnosticFragment().orElseThrow().begin().offset());
        assertEquals(17, error.diagnosticFragment().orElseThrow().end().offset());
        assertEquals(1, DiagnosticCollector.collect(partial).size());
        final var good = assertInstanceOf(Declaration.class, recovered.declarations().getLast()).declarators().getFirst();
        assertEquals("good", good.name());
        assertEquals("EXTERN", partial.property(good, Properties.STORAGE_CLASS).orElseThrow());
    }
}
