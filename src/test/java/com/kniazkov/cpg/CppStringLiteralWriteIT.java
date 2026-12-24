/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Subscript;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppStringLiteralWriteIT extends CliTestSupport {
    @Test
    void packagedCliReportsExactTypeErrorAndKeepsTheLiteralTarget() throws Exception {
        final Path fixture = Path.of("src/test/resources/fixtures/cpp/03/declarators/string-literal-write.cpp");
        Files.copy(fixture, temp.resolve("write.cpp"));
        final var result = run("--language", "cpp03", "write.cpp", "--json", "write.json");
        assertEquals(1, result.status(), result.error());
        final int column = Files.readString(fixture).indexOf("\"a\"[0]") + 1;
        assertEquals(List.of("write.cpp:1:" + column + ": ERROR " + DiagnosticCodes.INVALID_STRING_LITERAL_WRITE + " ASSIGNMENT, CHAR"),
            result.error().strip().lines().toList());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("write.json")));
        final var write = graph.treeNodes().stream().filter(Assignment.class::isInstance).map(Assignment.class::cast).findFirst().orElseThrow();
        final var target = assertInstanceOf(Subscript.class, write.left());
        final var element = assertInstanceOf(ComputedType.class, graph.edges(target).stream()
            .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
        assertEquals(CvQualifiers.CONST, element.qualifiers());
        assertEquals(ComputedType.Kind.CHAR, element.kind());
        assertTrue(graph.edges(write).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        assertTrue(graph.incoming(write, Relation.DFG_WRITE).isEmpty());
        assertEquals(1, DiagnosticCollector.collect(graph).size());
    }
}
