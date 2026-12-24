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
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppConditionScopeIT extends CliTestSupport {
    @Test
    void packagedCliKeepsWrittenConditionAndReportsControlledConflict() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/condition-scope.cpp"), temp.resolve("condition.cpp"));
        final var ok = run("--language", "cpp03", "condition.cpp", "--json", "condition.json");
        assertEquals(0, ok.status(), ok.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("condition.json")));
        final var unit = (TranslationUnit) graph.root();
        final var branch = (If) unit.functions().getFirst().body().statements().getFirst();
        final var condition = branch.conditionDeclaration().orElseThrow().declarators().getFirst();
        assertTrue(branch.conditionExpression().isEmpty());
        for (final var statement : java.util.List.of(branch.thenBranch(), branch.elseBranch().orElseThrow())) {
            final var use = ((Return) statement).expression().orElseThrow();
            assertEquals(Set.of(condition), graph.edges(use).stream().filter(e -> e.relation() == Relation.REFERS_TO)
                .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        }
        final var initializer = condition.initializer().orElseThrow();
        assertEquals(Set.of(unit.functions().getFirst().parameters().getFirst()),
            graph.edges(initializer).stream().filter(e -> e.relation() == Relation.REFERS_TO)
                .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        Files.writeString(temp.resolve("bad.cpp"), "int f(){for(int i=0;i<1;++i){int i;} return 1;}");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertTrue(bad.error().contains("scope.controlledRedeclaration i"), bad.error());
        final var recovered = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        assertEquals("scope.controlledRedeclaration", DiagnosticCollector.collect(recovered).getFirst().code());
        assertInstanceOf(Return.class, ((TranslationUnit) recovered.root()).functions().getFirst().body().statements().getLast());
    }
}
