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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppBaseTypeSpecifiersIT extends CliTestSupport {
    @Test
    void packagedCliWritesRawAndCanonicalBaseTypesAndRejectsBoolModifier() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarations/base-specifiers.cpp"), temp.resolve("base.cpp"));
        final var result = run("--language", "cpp03", "base.cpp", "--json", "base.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("base.json")));
        final var fn = ((TranslationUnit) graph.root()).functions().getFirst();
        final var declarations = fn.body().statements().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast).toList();
        assertEquals(List.of("unsigned long int", "int unsigned", "long double"), declarations.stream().map(Declaration::typeSpelling).toList());
        assertEquals(List.of("unsigned long", "unsigned int", "long double"), declarations.stream().map(Declaration::typeName).toList());
        final var kinds = declarations.stream().map(d -> assertInstanceOf(ComputedType.class,
            graph.edges(d.declarators().getFirst()).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node()).kind()).toList();
        assertEquals(List.of(ComputedType.Kind.UNSIGNED_LONG, ComputedType.Kind.UNSIGNED_INT, ComputedType.Kind.LONG_DOUBLE), kinds);
        Files.writeString(temp.resolve("invalid.cpp"), "int f() { signed bool invalid; return 0; }");
        final var invalid = run("--language", "cpp03", "invalid.cpp", "--json", "invalid.json");
        assertEquals(1, invalid.status(), invalid.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("invalid.json")));
        final var error = assertInstanceOf(ErrorStatement.class, ((TranslationUnit) partial.root()).functions().getFirst().body().statements().getFirst());
        assertEquals("syntax.invalidTypeSpecifiers", error.code());
        assertEquals(List.of("signed bool", "incompatibleTypeSpecifiers"), error.parameters());
        assertEquals(1, DiagnosticCollector.collect(partial).size());
        assertTrue(partial.edges(error).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
    }
}
