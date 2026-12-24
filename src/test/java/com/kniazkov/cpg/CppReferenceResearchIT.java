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
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppReferenceResearchIT extends CliTestSupport {
    @Test
    void packagedResearchFixturesPreserveKnownSyntaxAndRecovery() throws Exception {
        final Path fixtures = Path.of("src/test/resources/fixtures/cpp/03/declarators/research");
        Files.copy(fixtures.resolve("pc.cpp"), temp.resolve("pc.cpp"));
        final var run = run("--language", "cpp03", "pc.cpp", "--json", "pc.json");
        assertEquals(0, run.status(), run.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("pc.json")));
        final var unit = (TranslationUnit) graph.root();
        final var alias = assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst();
        assertEquals("Pc", alias.name());
        final var parameter = unit.functions().getFirst().parameters().getFirst();
        assertEquals("p", parameter.name().orElseThrow());
        assertEquals("const Pc", parameter.typeSpelling());
        final var pointer = assertInstanceOf(ComputedType.class, graph.edges(alias).stream()
            .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
        assertEquals(ComputedType.Kind.POINTER, pointer.kind());
        assertEquals(ComputedType.Kind.CHAR, assertInstanceOf(ComputedType.class, graph.edges(pointer).stream()
            .filter(edge -> edge.relation() == Relation.TYPE_ELEMENT).findFirst().orElseThrow().node()).kind());
        assertEquals(java.util.List.of(alias), graph.edges(parameter.typeIdentifier().orElseThrow()).stream()
            .filter(edge -> edge.relation() == Relation.REFERS_TO).map(edge -> edge.node()).toList());
        final var parameterType = assertInstanceOf(ComputedType.class, graph.edges(parameter).stream()
            .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
        assertEquals(com.kniazkov.cpg.tree.CvQualifiers.CONST, parameterType.qualifiers());
        assertSame(pointer, graph.edges(parameterType).stream().filter(edge -> edge.relation() == Relation.TYPE_UNQUALIFIED)
            .findFirst().orElseThrow().node());
        Files.copy(fixtures.resolve("direct.cpp"), temp.resolve("direct.cpp"));
        final var direct = run("--language", "cpp03", "direct.cpp", "--json", "direct.json");
        assertEquals(0, direct.status(), direct.error());
        final var directGraph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("direct.json")));
        final var r = assertInstanceOf(Declaration.class, ((TranslationUnit) directGraph.root()).declarations().get(1))
            .declarators().getFirst();
        assertEquals("r", r.name());
        final var reference = assertInstanceOf(ComputedType.class, directGraph.edges(r).stream()
            .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
        assertEquals(ComputedType.Kind.REFERENCE, reference.kind());
        assertEquals(com.kniazkov.cpg.tree.CvQualifiers.CONST, assertInstanceOf(ComputedType.class, directGraph.edges(reference)
            .stream().filter(edge -> edge.relation() == Relation.TYPE_ELEMENT).findFirst().orElseThrow().node()).qualifiers());
        Files.copy(fixtures.resolve("direct_bad.cpp"), temp.resolve("direct_bad.cpp"));
        final var invalid = run("--language", "cpp03", "direct_bad.cpp", "--json", "direct_bad.json");
        assertEquals(1, invalid.status(), invalid.error());
        assertEquals("direct_bad.cpp:1:13: ERROR syntax.qualifiedReference const", invalid.error().strip());
        final var recovery = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("direct_bad.json")));
        final var declarations = ((TranslationUnit) recovery.root()).declarations();
        final var error = assertInstanceOf(ErrorDeclaration.class, declarations.get(1));
        assertEquals(12, error.diagnosticFragment().orElseThrow().begin().offset());
        assertEquals(17, error.diagnosticFragment().orElseThrow().end().offset());
        assertEquals(1, DiagnosticCollector.collect(recovery).size());
        assertEquals("tail", assertInstanceOf(Declaration.class, declarations.getLast()).declarators().getFirst().name());
    }
}
