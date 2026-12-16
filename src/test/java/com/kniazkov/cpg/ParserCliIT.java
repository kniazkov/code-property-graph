/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ParserCliIT extends CliTestSupport {
    @Test
    void parseOnlyAndJsonWorkFromAnotherDirectory() throws Exception {
        assertEquals(new Result(0, ""), run("--language", "cpp03", COUNTER.toString()));
        try (var files = Files.list(temp)) { assertEquals(0, files.count()); }
        assertEquals(0, run("--json", "out.json", COUNTER.toString(), "--language", "cpp03").status());
        var graph = GraphDeserializer.deserialize(Files.readString(temp.resolve("out.json"))).orElseThrow();
        assertTrue(graph.nodes().stream().flatMap(n -> graph.edges(n).stream()).anyMatch(e -> e.relation() == Relation.CALLS));
    }

    @Test
    void argumentAndReadErrorsPrecedeOutput() throws Exception {
        for (var args : List.of(List.of(COUNTER.toString()), List.of("--language", "cpp03", "absent.cpp"),
                List.of("--language", "", COUNTER.toString()), List.of("--language", "unknown", COUNTER.toString()))) {
            var command = new ArrayList<>(args);
            command.addAll(List.of("--json", "never.json"));
            var result = run(command.toArray(String[]::new));
            assertNotEquals(0, result.status());
            assertFalse(result.error().isBlank());
            if (!args.contains("absent.cpp")) { assertTrue(result.error().contains("--language")); }
            assertFalse(Files.exists(temp.resolve("never.json")));
        }
    }

    @Test
    void recoveredErrorsStillExportAndAffectParseOnlyStatus() throws Exception {
        for (var name : List.of("002", "003")) {
            var fixture = CORPUS.resolve("t_5_7_1_" + name + ".fail.cpp").toString();
            var plain = run("--language", "cpp03", fixture);
            assertNotEquals(0, plain.status());
            assertTrue(plain.error().contains(name.equals("002") ? "missingExpression" : "type.invalidDereference"));
            var saved = run("--language", "cpp03", fixture, "--json", name + ".json");
            assertEquals(plain, saved);
            assertTrue(GraphDeserializer.deserialize(Files.readString(temp.resolve(name + ".json"))).isPresent());
        }
    }
}
