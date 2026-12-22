/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PartialHeaderGraphIT extends CliTestSupport {
    @Test
    void packagedCliExportsPartialGraphAndReportsExitCodeIndependently() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), PartialHeaderGraphFixture.MAIN);
        final var first = run("--language", "cpp03", "-Ivendor", "main.cpp", "--json", "missing.json", "--svg", "missing.svg");
        assertEquals(1, first.status(), first.error());
        assertTrue(Files.readString(temp.resolve("missing.svg")).contains("<svg"));
        final var missing = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("missing.json")));
        PartialHeaderGraphFixture.checkMain(missing, false);

        Files.createDirectories(temp.resolve("vendor/sdk"));
        Files.writeString(temp.resolve("vendor/sdk/tile.h"), PartialHeaderGraphFixture.SDK);
        final var second = run("--language", "cpp03", "-Ivendor", "main.cpp", "--json", "restored.json");
        assertEquals(1, second.status(), second.error());
        PartialHeaderGraphFixture.checkMain(GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("restored.json"))), true);
        PartialHeaderGraphFixture.checkMain(missing, false);

        Files.delete(temp.resolve("vendor/sdk/tile.h"));
        Files.writeString(temp.resolve("main.cpp"), "#include <sdk/tile.h>\nint twice(int x) { return x + x; }");
        final var allowed = run("--language", "cpp03", "-Ivendor", "--allow-missing-header", "sdk/tile.h",
            "main.cpp", "--json", "allowed.json");
        assertEquals(0, allowed.status(), allowed.error());
        final var optional = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("allowed.json")));
        PartialHeaderGraphFixture.checkMissing(optional, PartialHeaderGraphFixture.directives(optional).getFirst(),
            1, "<sdk/tile.h>", "sdk/tile.h", true);
    }

    @Test
    void packagedCliRetainsAbsWithoutInstallingStdlib() throws Exception {
        Files.createDirectories(temp.resolve("vendor"));
        Files.writeString(temp.resolve("main.cpp"), PartialHeaderGraphFixture.ABS);
        for (final boolean present : List.of(false, true)) {
            if (present) {
                Files.writeString(temp.resolve("vendor/stdlib.h"), "int abs(int);");
            }
            final var result = run("--language", "cpp03", "-Ivendor", "main.cpp", "--json", "abs.json");
            assertEquals(0, result.status(), result.error());
            PartialHeaderGraphFixture.checkAbs(GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("abs.json"))), present);
        }
    }
}
