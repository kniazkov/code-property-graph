/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class PreprocessorOptionsCliIT extends CliTestSupport {
    @Test
    void verifiesJoinedAndSeparateFlagsAndParseOnlyMode() throws Exception {
        Files.writeString(temp.resolve("mode.cpp"), "#ifdef DEBUG\nint mode() { return TILE; }\n#else\n"
            + "int mode() { return 0; }\n#endif\n");
        assertEquals(0, run("--language", "cpp03", "-Ione", "-I", "two", "-DTILE=16", "-UDEBUG",
            "-DDEBUG=1", "mode.cpp").status());
        try (var files = Files.list(temp)) {
            assertEquals(List.of("mode.cpp"), files.map(path -> path.getFileName().toString()).sorted().toList());
        }
        assertEquals(0, run("--language", "cpp03", "-Ione", "-I", "two", "-DTILE=8", "-D", "DEBUG=1",
            "-UDEBUG", "mode.cpp", "--json", "off.json").status());
        assertEquals(0, run("--language", "cpp03", "-I", "one", "-Itwo", "-DTILE=8", "-D", "TILE=16",
            "-U", "DEBUG", "-DDEBUG", "mode.cpp", "--json", "on.json").status());
        assertEquals(0, value("off.json"));
        assertEquals(16, value("on.json"));
        assertEquals(List.of(Path.of("one"), Path.of("two")), CommandLine.parse(new String[]{
            "--language", "cpp03", "-Ione", "-I", "two", "mode.cpp"
        }).translationUnit().includeDirectories());
        final var bad = run("--language", "cpp03", "-D=8", "mode.cpp", "--json", "bad.json");
        assertEquals(2, bad.status());
        assertTrue(bad.error().contains("Invalid macro name"));
        assertFalse(Files.exists(temp.resolve("bad.json")));
        assertEquals(2, run("-DTILE=8", "mode.cpp").status());
    }

    private int value(final String file) throws Exception {
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(file)));
        final var unit = (TranslationUnit) graph.root();
        final var returning = (Return) unit.functions().getFirst().body().statements().getFirst();
        return ((IntegerLiteral) returning.expression().orElseThrow()).value();
    }
}
