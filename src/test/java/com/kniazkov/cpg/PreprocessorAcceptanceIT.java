/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;

class PreprocessorAcceptanceIT extends CliTestSupport {
    @Test
    void packagedCliJsonAndGraphvizPreserveTheAcceptanceSample() throws Exception {
        final String source = Files.readString(PreprocessorAcceptanceTest.FIXTURE);
        Files.writeString(temp.resolve("acceptance.cpp"), source);
        assertEquals(new Result(0, ""), run("--language", "cpp03", "acceptance.cpp",
            "--json", "acceptance.json", "--svg", "acceptance.svg"));
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("acceptance.json")));
        PreprocessorAcceptanceTest.check(graph, source);
        final var svg = new SvgDocument(temp.resolve("acceptance.svg"));
        assertEquals(graph.nodes().size(), svg.nodes.size());
        svg.one("function", "name: ok");
        svg.one("namedCall", "name: log");
        svg.one("stringLiteral", "stringValue: tile:16");
        svg.one("stringLiteralPart", "stringValue: tile:", "stringSpelling: \"tile:\"");
        final var generated = svg.one("stringLiteralPart", "stringValue: 16", "stringSpelling: \"16\"");
        final var emitted = svg.one("cpp.macroToken", "name: \"16\"");
        final var expansion = svg.one("cpp.macroExpansion", "name: STR");
        assertTrue(svg.connects(generated, emitted, "STRING_PART_ORIGIN"));
        assertTrue(svg.connects(generated, expansion, "HAS_MACRO_EXPANSION"));
        assertTrue(svg.matching("cpp.macroToken", "name: 16").stream()
            .anyMatch(argument -> svg.connects(generated, argument, "MACRO_ARGUMENT_ORIGIN")));
        svg.one("cpp.inactiveCode", "condition: !(WIDTH == 16)");
        assertTrue(svg.matching("directiveOccurrence", "name: error").isEmpty());
    }
}
