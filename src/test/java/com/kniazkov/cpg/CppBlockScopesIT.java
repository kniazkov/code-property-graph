/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppBlockScopesIT extends CliTestSupport {
    @Test
    void packagedCliPreservesDirectScopeOwnersAndHiding() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/block-scopes.cpp"), temp.resolve("scopes.cpp"));
        final var result = run("--language", "cpp03", "scopes.cpp", "--json", "scopes.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("scopes.json")));
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var outer = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
        final var f = unit.functions().getFirst();
        final var local = ((Declaration) f.body().statements().getFirst()).declarators().getFirst();
        final var nested = assertInstanceOf(Block.class, f.body().statements().get(1));
        final var inner = ((Declaration) nested.statements().getFirst()).declarators().getFirst();
        final var call = assertInstanceOf(NamedCall.class, ((ExpressionStatement) nested.statements().getLast()).expression().orElseThrow());
        final var returned = ((Return) f.body().statements().getLast()).expression().orElseThrow();
        final var globalScope = graph.scope(unit).orElseThrow();
        final var localScope = graph.scope(f.body()).orElseThrow();
        final var innerScope = graph.scope(nested).orElseThrow();
        assertEquals(Set.of(globalScope), graph.incoming(outer, Relation.DECLARES));
        assertEquals(Set.of(localScope), graph.incoming(local, Relation.DECLARES));
        assertEquals(Set.of(innerScope), graph.incoming(inner, Relation.DECLARES));
        assertEquals(Set.of(localScope), graph.edges(innerScope).stream().filter(e -> e.relation() == Relation.PARENT_SCOPE)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(inner), graph.edges(call.arguments().getFirst()).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(local), graph.edges(returned).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
    }
}
