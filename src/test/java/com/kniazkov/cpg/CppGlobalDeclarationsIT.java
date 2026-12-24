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
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppGlobalDeclarationsIT extends CliTestSupport {
    @Test
    void cliWritesOrderedGlobalsAndRecoversMissingListSlot() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/global-objects.cpp"), temp.resolve("global.cpp"));
        final var result = run("--language", "cpp03", "global.cpp", "--json", "global.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("global.json")));
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var decl = assertInstanceOf(Declaration.class, unit.declarations().getFirst());
        assertEquals(List.of("a", "b"), decl.declarators().stream().map(Declarator::name).toList());
        assertEquals(List.of(1, 2), decl.declarators().stream().map(d ->
            assertInstanceOf(IntegerLiteral.class, d.initializer().orElseThrow()).value()).toList());
        final var use = assertInstanceOf(Variable.class, assertInstanceOf(Return.class,
            unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
        assertSame(decl.declarators().getLast(), graph.edges(use).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .findFirst().orElseThrow().node());
        Files.writeString(temp.resolve("broken.cpp"), "int a=1,, b=2; int f() { return b; }");
        final var invalid = run("--language", "cpp03", "broken.cpp", "--json", "broken.json");
        assertEquals(1, invalid.status(), invalid.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("broken.json")));
        final var broken = assertInstanceOf(Declaration.class, ((TranslationUnit) partial.root()).declarations().getFirst());
        assertEquals(List.of("a", "b"), broken.declarators().stream().map(Declarator::name).toList());
        assertEquals(3, broken.initDeclarators().size());
        final var error = assertInstanceOf(ErrorDeclarator.class, broken.initDeclarators().get(1));
        assertEquals("expectedToken", error.code());
        assertEquals(1, DiagnosticCollector.collect(partial).size());
    }
}
