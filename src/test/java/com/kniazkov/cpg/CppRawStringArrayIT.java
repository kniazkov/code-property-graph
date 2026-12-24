/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.Subscript;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppRawStringArrayIT extends CliTestSupport {
    @Test
    void packagedCliAndGraphvizRepresentRawUnitsWithoutText() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/raw-string-array.cpp"), temp.resolve("raw.cpp"));
        final var result = run("--language", "cpp03", "raw.cpp", "--json", "raw.json", "--svg", "raw.svg");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("raw.json")));
        final var literals = graph.treeNodes().stream().filter(StringLiteral.class::isInstance).map(StringLiteral.class::cast)
            .sorted(java.util.Comparator.comparingInt(n -> n.fragment().orElseThrow().begin().offset())).toList();
        assertEquals(2, literals.size());
        assertTrue(literals.stream().allMatch(literal -> literal.decodedValue().isEmpty()));
        assertEquals(List.of(0x110000, 0xd800), literals.stream().map(literal -> literal.executionCodes().orElseThrow()
            .getFirst().intValueExact()).toList());
        final var svg = new SvgDocument(temp.resolve("raw.svg"));
        assertEquals(graph.nodes().size(), svg.nodes.size());
        assertTrue(Files.readString(temp.resolve("raw.svg")).contains("stringTextUnavailable"));

        Files.writeString(temp.resolve("index.cpp"), "int f(){ return L\"\\x110000\"[0]; }");
        final var index = run("--language", "cpp03", "index.cpp", "--json", "index.json");
        assertEquals(0, index.status(), index.error());
        final var indexed = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("index.json")));
        final var subscript = indexed.treeNodes().stream().filter(Subscript.class::isInstance).findFirst().orElseThrow();
        assertEquals(BigInteger.valueOf(0x110000), indexed.property(subscript, Properties.STRING_ELEMENT_CODE).orElseThrow());

        Files.writeString(temp.resolve("bad.cpp"), "int bad(){return L\"\\x80000000\";} int tail(){return 1;}");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertTrue(bad.error().contains("syntax.invalidStringLiteral"));
        assertTrue(bad.error().contains("numericEscapeOutOfRange"));
        assertEquals(1, DiagnosticCollector.collect(GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")))).size());
    }
}
