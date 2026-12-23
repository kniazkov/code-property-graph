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
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppAlternativeTokensIT extends CliTestSupport {
    @Test
    void exactDigraphAndWordExampleAndGeneratedAlternativeHaveSameGraph() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lexical/keywords/alternative-example.cpp"),
            temp.resolve("alternative.cpp"));
        Files.writeString(temp.resolve("primary.cpp"), "int f(int x) { return x && x; }\n");
        Files.writeString(temp.resolve("generated.cpp"),
            "#define OPEN <%\n#define OP and\n#define CLOSE %>\nint f(int x) OPEN return x OP x; CLOSE\n");
        for (final String form : List.of("alternative", "primary", "generated")) {
            final var run = run("--language", "cpp03", form + ".cpp", "--json", form + ".json");
            assertEquals(0, run.status(), run.error());
            assertEquals("", run.error());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(form + ".json")));
            final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
            final var and = assertInstanceOf(LogicalAnd.class,
                assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
            for (final var use : List.of(and.left(), and.right())) {
                assertSame(f.parameters().getFirst(), graph.edges(use).stream()
                    .filter(edge -> edge.relation() == Relation.REFERS_TO).findFirst().orElseThrow().node());
            }
            assertEquals(ComputedType.Kind.BOOL, assertInstanceOf(ComputedType.class,
                graph.edges(and).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE)
                    .findFirst().orElseThrow().node()).kind());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final String spelling = switch (form) {
                case "primary" -> "x && x";
                case "generated" -> "x OP x";
                default -> "x and x";
            };
            final String input = Files.readString(temp.resolve(form + ".cpp"));
            final int begin = input.indexOf(spelling);
            assertEquals(begin, and.fragment().orElseThrow().begin().offset());
            assertEquals(begin + spelling.length(), and.fragment().orElseThrow().end().offset());
        }
    }
}
