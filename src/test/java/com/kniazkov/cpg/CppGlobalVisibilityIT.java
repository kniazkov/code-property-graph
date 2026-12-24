/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppGlobalVisibilityIT extends CliTestSupport {
    @Test
    void packagedCliPreservesBeforeAndAfterHeaderBindings() throws Exception {
        final String fixture = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/global-visibility.cpp"));
        final String function = fixture.substring("int n; ".length());
        Files.writeString(temp.resolve("global.h"), " ".repeat(200) + "int n;\n");
        for (final boolean before : new boolean[]{true, false}) {
            Files.writeString(temp.resolve("lookup.cpp"), before ? "#include \"global.h\"\n" + function
                : function + "#include \"global.h\"\n");
            final var result = run("--language", "cpp03", "lookup.cpp", "--json", "lookup.json");
            assertEquals(0, result.status(), result.error());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("lookup.json")));
            final var unit = (TranslationUnit) graph.root();
            final var outer = unit.declarations().stream().filter(Declaration.class::isInstance)
                .map(Declaration.class::cast).findFirst().orElseThrow().declarators().getFirst();
            final var statements = unit.functions().getFirst().body().statements();
            final var x = ((Declaration) statements.getFirst()).declarators().getFirst();
            final var local = ((Declaration) statements.get(1)).declarators().getFirst();
            final var sum = assertInstanceOf(BinaryOperator.class, ((Return) statements.getLast()).expression().orElseThrow());
            final var first = x.initializer().orElseThrow();
            assertEquals(before ? Set.of(outer) : Set.of(), graph.edges(first).stream().filter(e -> e.relation() == Relation.REFERS_TO)
                .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
            assertEquals(Set.of(local), graph.edges(sum.right()).stream().filter(e -> e.relation() == Relation.REFERS_TO)
                .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
            assertEquals("global.h", Path.of(outer.fragment().orElseThrow().source().name()).getFileName().toString());
        }
    }
}
