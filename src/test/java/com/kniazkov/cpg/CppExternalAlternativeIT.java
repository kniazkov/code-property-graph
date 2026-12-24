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
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppExternalAlternativeIT extends CliTestSupport {
    @Test
    void packagedCliSelectsTheIncludedTypeAndKeepsActualBinding() throws Exception {
        final String fixture = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/external-alternative.cpp"));
        assertEquals("typedef int T; int f() { T * x; return 0; }\n", fixture);
        Files.writeString(temp.resolve("type.h"), "typedef int T;\n");
        Files.writeString(temp.resolve("source.cpp"), fixture.replace("typedef int T; ", "#include \"type.h\"\n"));
        final var result = run("--language", "cpp03", "source.cpp", "--json", "source.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("source.json")));
        final var unit = (TranslationUnit) graph.root();
        final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
        final var declaration = assertInstanceOf(Declaration.class, unit.functions().getFirst().body().statements().getFirst());
        assertEquals(java.util.List.of(alias), graph.edges(declaration.typeIdentifier().orElseThrow()).stream()
            .filter(edge -> edge.relation() == Relation.REFERS_TO).map(edge -> edge.node()).toList());
        final var computed = assertInstanceOf(ComputedType.class, graph.edges(declaration.declarators().getFirst()).stream()
            .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
        assertEquals(ComputedType.Kind.POINTER, computed.kind());
    }
}
