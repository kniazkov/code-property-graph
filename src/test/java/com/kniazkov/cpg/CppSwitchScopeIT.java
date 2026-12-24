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
import com.kniazkov.cpg.tree.CaseLabel;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppSwitchScopeIT extends CliTestSupport {
    @Test
    void packagedCliAndGraphvizPreserveDeclarationConditionAndCaseLabels() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/switch-condition.cpp"), temp.resolve("switch.cpp"));
        final var ok = run("--language", "cpp03", "switch.cpp", "--json", "switch.json", "--svg", "switch.svg");
        assertEquals(0, ok.status(), ok.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("switch.json")));
        final var selection = (Switch) ((TranslationUnit) graph.root()).functions().getFirst().body().statements().getFirst();
        final var v = selection.conditionDeclaration().orElseThrow().declarators().getFirst();
        final var caseLabel = (CaseLabel) ((Block) selection.body()).statements().getFirst();
        final var use = ((Return) caseLabel.body()).expression().orElseThrow();
        assertEquals(Set.of(v), graph.edges(use).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        final var svg = new SvgDocument(temp.resolve("switch.svg"));
        assertEquals(graph.nodes().size(), svg.nodes.size());
        assertTrue(svg.connects(svg.one("variable", "name: v"), svg.one("declarator", "name: v"), "REFERS_TO"));
        assertNotNull(svg.one("switch"));
        assertNotNull(svg.one("caseLabel"));
        assertNotNull(svg.one("defaultLabel"));
        assertTrue(Files.readString(temp.resolve("switch.svg")).contains("conditionDeclaration"));

        Files.writeString(temp.resolve("bad.cpp"), "int f(int k){switch(int v=k){case 1:int v; default:return 0;} return k;}");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertTrue(bad.error().contains("scope.controlledRedeclaration v"), bad.error());
        final var recovered = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        assertEquals("scope.controlledRedeclaration", DiagnosticCollector.collect(recovered).getFirst().code());
    }
}
