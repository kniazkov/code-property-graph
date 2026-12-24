/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppRecursiveArrayDeclaratorIT extends CliTestSupport {
    @Test
    void packagedRecursiveTypesAndForbiddenFormsRetainExactGraphShape() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/recursive-array.cpp"), temp.resolve("recursive.cpp"));
        final var result = run("--language", "cpp03", "recursive.cpp", "--json", "recursive.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("recursive.json")));
        final var declarations = ((TranslationUnit) graph.root()).declarations().stream()
            .map(node -> assertInstanceOf(Declaration.class, node).declarators().getFirst()).toList();
        final var a = type(graph, declarations.get(0), Relation.HAS_TYPE);
        final var b = type(graph, declarations.get(1), Relation.HAS_TYPE);
        final var x = type(graph, declarations.get(2), Relation.HAS_TYPE);
        final var r = type(graph, declarations.get(3), Relation.HAS_TYPE);
        assertEquals(ComputedType.Kind.ARRAY, a.kind());
        assertEquals(BigInteger.valueOf(3), a.arrayBound().orElseThrow());
        assertEquals(ComputedType.Kind.POINTER, type(graph, a, Relation.TYPE_ELEMENT).kind());
        assertEquals(ComputedType.Kind.POINTER, b.kind());
        assertEquals(ComputedType.Kind.ARRAY, x.kind());
        assertEquals(BigInteger.valueOf(3), x.arrayBound().orElseThrow());
        assertEquals(ComputedType.Kind.REFERENCE, r.kind());
        assertSame(x, type(graph, b, Relation.TYPE_ELEMENT));
        assertSame(x, type(graph, r, Relation.TYPE_ELEMENT));
        Files.writeString(temp.resolve("bad.cpp"), "int &refs[3]; int &*bad; void empty[3]; void *raw[3]; int tail;");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        assertEquals(List.of("type.invalidArrayElement", "type.invalidReferenceDeclarator", "type.invalidArrayElement"),
            DiagnosticCollector.collect(partial).stream().map(Diagnostic::code).toList());
        final var recovered = ((TranslationUnit) partial.root()).declarations().stream()
            .map(node -> assertInstanceOf(Declaration.class, node).declarators().getFirst()).toList();
        for (int index = 0; index < 3; index++) {
            assertTrue(partial.edges(recovered.get(index)).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        }
        final var raw = type(partial, recovered.get(3), Relation.HAS_TYPE);
        assertEquals(ComputedType.Kind.ARRAY, raw.kind());
        assertEquals(ComputedType.Kind.VOID, type(partial, type(partial, raw, Relation.TYPE_ELEMENT), Relation.TYPE_ELEMENT).kind());
        assertEquals("tail", recovered.getLast().name());
    }

    private static ComputedType type(final Graph graph, final Node node, final Relation relation) {
        return assertInstanceOf(ComputedType.class, graph.edges(node).stream().filter(edge -> edge.relation() == relation)
            .findFirst().orElseThrow().node());
    }
}
