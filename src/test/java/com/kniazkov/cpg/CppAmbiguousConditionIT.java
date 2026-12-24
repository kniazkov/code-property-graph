/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AmbiguousCondition;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppAmbiguousConditionIT extends CliTestSupport {
    @Test
    void packagedCliRendersCommittedAndUnresolvedConditions() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/ambiguous-condition.cpp"), temp.resolve("known.cpp"));
        final var known = run("--language", "cpp03", "known.cpp", "--json", "known.json", "--svg", "known.svg");
        assertEquals(0, known.status(), known.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("known.json")));
        final var body = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
        assertTrue(((If) body.getFirst()).conditionDeclaration().isPresent());
        assertTrue(((For) body.get(1)).conditionDeclaration().isPresent());
        assertTrue(Files.size(temp.resolve("known.svg")) > 0);
        Files.writeString(temp.resolve("unknown.cpp"), "int f(int *p){ if(T*x=p) return 1; for(;T*y=p;) return 2; return 0; }");
        final var unknown = run("--language", "cpp03", "unknown.cpp", "--json", "unknown.json", "--svg", "unknown.svg");
        assertEquals(0, unknown.status(), unknown.error());
        final var unresolved = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("unknown.json")));
        final var statements = ((TranslationUnit) unresolved.root()).functions().getFirst().body().statements();
        final var branch = (If) statements.getFirst();
        final var loop = (For) statements.get(1);
        for (final AmbiguousCondition choice : java.util.List.of(branch.conditionAmbiguity().orElseThrow(), loop.conditionAmbiguity().orElseThrow())) {
            assertTrue(unresolved.incoming(choice.declaration().declarators().getFirst(), Relation.DECLARES).isEmpty());
            assertTrue(unresolved.edges(choice).isEmpty());
        }
        assertTrue(Files.size(temp.resolve("unknown.svg")) > 0);
        assertTrue(Files.readString(temp.resolve("unknown.svg")).contains("ambiguousCondition"));
    }
}
