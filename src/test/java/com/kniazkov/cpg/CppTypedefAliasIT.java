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
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppTypedefAliasIT extends CliTestSupport {
    @Test
    void packagedCliKeepsAliasNamesAndCanonicalTypeIdentities() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/typedef-alias.cpp"), temp.resolve("alias.cpp"));
        final var ok = run("--language", "cpp03", "alias.cpp", "--json", "alias.json");
        assertEquals(0, ok.status(), ok.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("alias.json")));
        final var unit = (TranslationUnit) graph.root();
        final var aliases = (Declaration) unit.declarations().getFirst();
        final var i = aliases.declarators().getFirst();
        final var ip = aliases.declarators().getLast();
        final var n = (Declaration) unit.declarations().get(1);
        final var p = (Declaration) unit.declarations().get(2);
        assertEquals(Set.of(i), graph.edges(n.typeIdentifier().orElseThrow()).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(ip), graph.edges(p.typeIdentifier().orElseThrow()).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        final var base = graph.edges(i).stream().filter(e -> e.relation() == Relation.HAS_TYPE).map(e -> e.node()).findFirst().orElseThrow();
        final var ptr = graph.edges(ip).stream().filter(e -> e.relation() == Relation.HAS_TYPE).map(e -> e.node()).findFirst().orElseThrow();
        assertEquals(ComputedType.Kind.INT, ((ComputedType) base).kind());
        assertEquals(ComputedType.Kind.POINTER, ((ComputedType) ptr).kind());
        for (final Node value : java.util.List.of(n.declarators().getFirst(), p.declarators().getFirst())) {
            assertEquals(Set.of(value == n.declarators().getFirst() ? base : ptr), graph.edges(value).stream()
                .filter(e -> e.relation() == Relation.HAS_TYPE).map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        }
        assertEquals(Set.of(base), graph.edges(ptr).stream().filter(e -> e.relation() == Relation.TYPE_ELEMENT)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
    }
}
