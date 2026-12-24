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
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.While;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppWhileScopeIT extends CliTestSupport {
    @Test
    void packagedCliAndGraphvizPreserveDeclarationConditionAndConflict() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/while-condition.cpp"), temp.resolve("while.cpp"));
        final var ok = run("--language", "cpp03", "while.cpp", "--json", "while.json", "--svg", "while.svg");
        assertEquals(0, ok.status(), ok.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("while.json")));
        final var unit = (TranslationUnit) graph.root();
        final var loop = (While) unit.functions().getFirst().body().statements().getFirst();
        final var v = loop.conditionDeclaration().orElseThrow().declarators().getFirst();
        final var use = ((Return) ((Block) loop.body()).statements().getFirst()).expression().orElseThrow();
        assertEquals(Set.of(v), graph.edges(use).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        final var svg = new SvgDocument(temp.resolve("while.svg"));
        assertEquals(graph.nodes().size(), svg.nodes.size());
        assertTrue(svg.connects(svg.one("variable", "name: v"), svg.one("declarator", "name: v"), "REFERS_TO"));
        assertNotNull(svg.one("while"));
        assertTrue(Files.readString(temp.resolve("while.svg")).contains("conditionDeclaration"));
        Files.writeString(temp.resolve("bad.cpp"), "int f(int k){while(int v=k){int v;} return k;}");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertTrue(bad.error().contains("scope.controlledRedeclaration v"), bad.error());
        final var recovered = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        assertEquals("scope.controlledRedeclaration", DiagnosticCollector.collect(recovered).getFirst().code());
    }
}
