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
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.StaticCast;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppExplicitTypeIdIT extends CliTestSupport {
    @Test
    void packagedCliKeepsActualNamedCastTargetAndNoInventedResult() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/static-cast.cpp"), temp.resolve("cast.cpp"));
        final var result = run("--language", "cpp03", "cast.cpp", "--json", "cast.json", "--svg", "cast.svg");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("cast.json")));
        final var unit = (TranslationUnit) graph.root();
        final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
        final var cast = assertInstanceOf(StaticCast.class, ((Return) unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
        final var identifier = cast.target().typeIdentifier().orElseThrow();
        assertEquals(java.util.List.of(alias), graph.edges(identifier).stream()
            .filter(e -> e.relation() == Relation.REFERS_TO).map(e -> e.node()).toList());
        assertEquals(ComputedType.Kind.INT, ((ComputedType) graph.edges(cast.target()).stream()
            .filter(e -> e.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node()).kind());
        assertTrue(graph.edges(cast).stream().noneMatch(e -> e.relation() == Relation.HAS_TYPE || e.relation() == Relation.HAS_CONVERSION || e.relation() == Relation.CALLS));
        assertTrue(Files.readString(temp.resolve("cast.svg")).contains("staticCast"));
    }
}
