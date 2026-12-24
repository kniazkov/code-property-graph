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
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppRawCharacterUnitsIT extends CliTestSupport {
    @Test
    void packagedCliAndSvgRetainExactCharacterUnitEvidence() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/literals/raw-character-units.cpp"), temp.resolve("raw.cpp"));
        final var result = run("--language", "cpp03", "--cpp-character-profile", "ascii-wchar32",
            "raw.cpp", "--json", "raw.json", "--svg", "raw.svg");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("raw.json")));
        final var chars = graph.treeNodes().stream().filter(CharacterLiteral.class::isInstance).map(CharacterLiteral.class::cast)
            .sorted(Comparator.comparingInt(n -> n.fragment().orElseThrow().begin().offset())).toList();
        assertEquals(3, chars.size());
        assertEquals(List.of(-1, 0xd800, 0x110000), chars.stream().map(n -> n.exactValue().intValueExact()).toList());
        assertEquals(List.of(255, 0xd800, 0x110000), chars.stream().map(n -> n.executionCodes().orElseThrow().getFirst().intValueExact()).toList());
        assertEquals("ÿ", chars.getFirst().decoded());
        assertTrue(chars.get(1).decodedValue().isEmpty());
        assertTrue(chars.getLast().decodedValue().isEmpty());
        for (int i = 0; i < chars.size(); i++) {
            final var type = assertInstanceOf(ComputedType.class, graph.edges(chars.get(i)).stream()
                .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
            assertEquals(i == 0 ? ComputedType.Kind.CHAR : ComputedType.Kind.WCHAR_T, type.kind());
        }
        final var svg = new SvgDocument(temp.resolve("raw.svg"));
        assertEquals(graph.nodes().size(), svg.nodes.size());
        assertTrue(Files.readString(temp.resolve("raw.svg")).contains("characterTextUnavailable"));

        Files.writeString(temp.resolve("bad.cpp"), "int bad(){return '\\x100';} int tail(){return 1;}");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertTrue(bad.error().contains("syntax.invalidCharacterLiteral"));
        assertTrue(bad.error().contains("numericEscapeOutOfRange"));
        assertEquals(1, DiagnosticCollector.collect(GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")))).size());
    }
}
