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
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppRepeatedTypedefIT extends CliTestSupport {
    @Test
    void packagedCliReportsExactConflictButPreservesEarlierAliasAndCanonicalType() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/repeated-typedef.cpp"), temp.resolve("repeat.cpp"));
        final var result = run("--language", "cpp03", "repeat.cpp", "--json", "repeat.json");
        assertEquals(1, result.status(), result.error());
        assertTrue(result.error().contains("ERROR type.conflictingTypedef I"), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("repeat.json")));
        final var unit = (TranslationUnit) graph.root();
        final var first = ((Declaration) unit.declarations().get(0)).declarators().getFirst();
        final var j = ((Declaration) unit.declarations().get(1)).declarators().getFirst();
        final var third = ((Declaration) unit.declarations().get(2)).declarators().getFirst();
        final var conflict = ((Declaration) unit.declarations().get(3)).declarators().getFirst();
        final var value = (Declaration) unit.declarations().get(4);
        final var type = (ComputedType) graph.edges(first).stream().filter(e -> e.relation() == Relation.HAS_TYPE)
            .findFirst().orElseThrow().node();
        assertEquals(ComputedType.Kind.INT, type.kind());
        for (final var node : java.util.List.of(j, third, value.declarators().getFirst())) {
            assertEquals(Set.of(type), graph.edges(node).stream().filter(e -> e.relation() == Relation.HAS_TYPE)
                .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        }
        assertEquals(Set.of(j), graph.edges(value.typeIdentifier().orElseThrow()).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        final var diagnostics = DiagnosticCollector.findings(graph);
        assertEquals(1, diagnostics.size());
        assertEquals(java.util.List.of(conflict), diagnostics.getFirst().anchors());
        assertEquals(conflict.fragment().orElseThrow().begin(), diagnostics.getFirst().diagnostic().fragment().orElseThrow().begin());
        assertEquals(conflict.fragment().orElseThrow().end(), diagnostics.getFirst().diagnostic().fragment().orElseThrow().end());
    }
}
