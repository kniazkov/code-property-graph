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
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppParameterScopeIT extends CliTestSupport {
    @Test
    void packagedCliKeepsPrototypeAndDefinitionScopesAndReportsLocalConflict() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/parameter-scope.cpp"), temp.resolve("parameter.cpp"));
        final var ok = run("--language", "cpp03", "parameter.cpp", "--json", "parameter.json");
        assertEquals(0, ok.status(), ok.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("parameter.json")));
        final var unit = (TranslationUnit) graph.root();
        final var global = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
        final var g = unit.functions().get(1);
        final var f = unit.functions().getLast();
        final var x = ((Return) g.body().statements().getFirst()).expression().orElseThrow();
        final var y = ((Return) f.body().statements().getFirst()).expression().orElseThrow();
        assertEquals(Set.of(global), graph.edges(x).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(f.parameters().getFirst()), graph.edges(y).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        Files.writeString(temp.resolve("bad.cpp"), "int f(int p){int p; return p;} int g(){return 1;}");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertTrue(bad.error().contains("scope.parameterRedeclaration p"), bad.error());
        final var recovered = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var recoveredUnit = (TranslationUnit) recovered.root();
        assertEquals(2, recoveredUnit.functions().size());
        final var use = ((Return) recoveredUnit.functions().getFirst().body().statements().getLast()).expression().orElseThrow();
        assertTrue(recovered.edges(use).stream().noneMatch(e -> e.relation() == Relation.REFERS_TO));
        assertEquals("scope.parameterRedeclaration", DiagnosticCollector.collect(recovered).getFirst().code());
    }
}
