/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AmbiguousSizeof;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.StaticCast;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppContextualSizeofIT extends CliTestSupport {
    @Test
    void packagedCliRetainsKnownAndUnknownSizeofForms() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/contextual-sizeof.cpp"), temp.resolve("known.cpp"));
        final var known = run("--language", "cpp03", "known.cpp", "--json", "known.json", "--svg", "known.svg");
        assertEquals(0, known.status(), known.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("known.json")));
        final var unit = (TranslationUnit) graph.root();
        final var addition = assertInstanceOf(Addition.class, ((Return) unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
        final var size = assertInstanceOf(Sizeof.class, addition.left());
        assertInstanceOf(StaticCast.class, addition.right());
        final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
        assertEquals(java.util.List.of(alias), graph.edges(size.typeId().orElseThrow().typeIdentifier().orElseThrow()).stream()
            .filter(e -> e.relation() == Relation.REFERS_TO).map(e -> e.node()).toList());
        assertTrue(Files.size(temp.resolve("known.svg")) > 0);
        Files.writeString(temp.resolve("unknown.cpp"), "int f(){return sizeof(T);}");
        final var unknown = run("--language", "cpp03", "unknown.cpp", "--json", "unknown.json", "--svg", "unknown.svg");
        assertEquals(0, unknown.status(), unknown.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("unknown.json")));
        final var choice = assertInstanceOf(AmbiguousSizeof.class, ((Return) ((TranslationUnit) partial.root())
            .functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
        assertTrue(partial.edges(choice).isEmpty());
        assertTrue(Files.readString(temp.resolve("unknown.svg")).contains("ambiguousSizeof"));
    }
}
