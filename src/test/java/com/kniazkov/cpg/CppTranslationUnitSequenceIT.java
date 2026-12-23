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
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.json.Json;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppTranslationUnitSequenceIT extends CliTestSupport {
    @Test
    void cliWritesOneCanonicalOrderedRoleAndPreservesTypes() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/ordered.cpp"), temp.resolve("ordered.cpp"));
        final var result = run("--language", "cpp03", "ordered.cpp", "--json", "ordered.json");
        assertEquals(0, result.status(), result.error());
        final String json = Files.readString(temp.resolve("ordered.json"));
        final var children = Json.parse(json).objectValueOrThrow().element("root").orElseThrow()
            .objectValueOrThrow().element("children").orElseThrow().objectValueOrThrow();
        assertTrue(children.element(Identifiers.DECLARATION).isPresent());
        assertTrue(children.element(Identifiers.FUNCTION).isEmpty());
        assertTrue(children.element(Identifiers.CPP_CLASS).isEmpty());
        final var graph = GraphDeserializer.deserializeOrThrow(json);
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        assertEquals(List.of("a", "C", "b"), unit.declarations().stream()
            .map(node -> node.property(Properties.NAME).orElseThrow()).toList());
        assertSame(unit.functions().getFirst(), unit.declarations().getFirst());
        assertSame(unit.classes().getFirst(), unit.declarations().get(1));
        assertSame(unit.functions().getLast(), unit.declarations().getLast());
        assertTrue(unit.declarationSequenceKnown());
        final var returned = assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
            unit.functions().getLast().body().statements().getFirst()).expression().orElseThrow());
        assertEquals(1, returned.value());
        assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class, graph.edges(returned).stream()
            .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node()).kind());
    }
}
