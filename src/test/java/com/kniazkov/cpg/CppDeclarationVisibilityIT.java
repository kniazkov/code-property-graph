/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppDeclarationVisibilityIT extends CliTestSupport {
    @Test
    void packagedCliUsesCompleteBoundaryAndRecoversAcrossSamePhysicalOffsets() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lookup/point-of-declaration.cpp"), temp.resolve("point.cpp"));
        final var ok = run("--language", "cpp03", "point.cpp", "--json", "point.json");
        assertEquals(0, ok.status(), ok.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("point.json")));
        final var root = (TranslationUnit) graph.root();
        final var outer = ((Declaration) root.declarations().getFirst()).declarators().getFirst();
        final var local = ((Declaration) root.functions().getFirst().body().statements().getFirst()).declarators().getFirst();
        final var bound = ((ArraySpecifier) local.modifiers().getLast()).bound().orElseThrow();
        assertEquals(Set.of(outer), graph.edges(bound).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        assertTrue(graph.property(bound, Properties.TOKEN_ORDINAL).orElseThrow() < graph.property(local, Properties.DECLARATION_ORDER).orElseThrow());

        Files.writeString(temp.resolve("before.h"), "LOAD(a,+);\n");
        Files.writeString(temp.resolve("after.h"), "LOAD(a,+);\n");
        Files.writeString(temp.resolve("recovery.cpp"), "#define LOAD(x) 1\nint a; int f(){\n#include \"before.h\"\nint a=2;\n#include \"after.h\"\nreturn a;\n}");
        final var bad = run("--language", "cpp03", "recovery.cpp", "--json", "recovery.json");
        assertEquals(1, bad.status(), bad.error());
        final var recovered = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("recovery.json")));
        final var unit = (TranslationUnit) recovered.root();
        final var before = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
        final var statements = unit.functions().getFirst().body().statements();
        final var inner = ((Declaration) statements.get(1)).declarators().getFirst();
        final var one = assertInstanceOf(ErrorExpression.class, ((ExpressionStatement) statements.getFirst()).expression().orElseThrow());
        final var two = assertInstanceOf(ErrorExpression.class, ((ExpressionStatement) statements.get(2)).expression().orElseThrow());
        final var first = assertInstanceOf(Variable.class, one.children("recoveredArgument").getFirst());
        final var second = assertInstanceOf(Variable.class, two.children("recoveredArgument").getFirst());
        assertTrue(first.property(Properties.TOKEN_ORDINAL).isEmpty());
        assertTrue(second.property(Properties.TOKEN_ORDINAL).isEmpty());
        assertTrue(one.property(Properties.RECOVERY_ORDINAL).orElseThrow() < inner.property(Properties.DECLARATION_ORDER).orElseThrow());
        assertTrue(inner.property(Properties.DECLARATION_ORDER).orElseThrow() <= two.property(Properties.RECOVERY_ORDINAL).orElseThrow());
        assertEquals(Set.of(before), recovered.edges(first).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(inner), recovered.edges(second).stream().filter(e -> e.relation() == Relation.REFERS_TO)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()));
    }
}
