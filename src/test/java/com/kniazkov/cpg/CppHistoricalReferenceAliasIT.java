/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppHistoricalReferenceAliasIT extends CliTestSupport {
    @Test
    void packagedCliDistinguishesIgnoredAliasCvAndHistoricalReferentUnion() throws Exception {
        final String fixture = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/reference-alias.cpp"));
        Files.writeString(temp.resolve("reference.cpp"), fixture + "const RI a=n; const RI& b=n; const int& direct=n;");
        final var ok = run("--language", "cpp03", "reference.cpp", "--json", "reference.json");
        assertEquals(0, ok.status(), ok.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("reference.json")));
        final var unit = (TranslationUnit) graph.root();
        final var alias = ((Declaration) unit.declarations().get(1)).declarators().getFirst();
        final var r = ((Declaration) unit.declarations().get(2)).declarators().getFirst();
        final var a = (Declaration) unit.declarations().get(3);
        final var b = (Declaration) unit.declarations().get(4);
        final var direct = ((Declaration) unit.declarations().get(5)).declarators().getFirst();
        final var canonical = graph.edges(alias).stream().filter(e -> e.relation() == Relation.HAS_TYPE)
            .map(e -> e.node()).findFirst().orElseThrow();
        for (final var node : java.util.List.of(r, a.declarators().getFirst())) {
            assertEquals(Set.of(canonical), graph.edges(node).stream().filter(e -> e.relation() == Relation.HAS_TYPE)
                .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        }
        final var qualified = (ComputedType) graph.edges(b.declarators().getFirst()).stream()
            .filter(e -> e.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node();
        assertEquals(ComputedType.Kind.REFERENCE, qualified.kind());
        assertEquals(CvQualifiers.NONE, qualified.qualifiers());
        assertEquals(Set.of(qualified), graph.edges(direct).stream().filter(e -> e.relation() == Relation.HAS_TYPE)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        final var referent = (ComputedType) graph.edges(qualified).stream().filter(e -> e.relation() == Relation.TYPE_ELEMENT)
            .findFirst().orElseThrow().node();
        assertEquals(CvQualifiers.CONST, referent.qualifiers());
        for (final var declaration : java.util.List.of(a, b)) {
            assertEquals(Set.of(alias), graph.edges(declaration.typeIdentifier().orElseThrow()).stream()
                .filter(e -> e.relation() == Relation.REFERS_TO).map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        }
    }
}
