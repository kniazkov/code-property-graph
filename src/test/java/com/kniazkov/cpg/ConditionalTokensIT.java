/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConditionalTokensIT extends CliTestSupport {
    @Test
    void packagedCliDistinguishesKeywordOperandsFromForbiddenConstructs() throws Exception {
        final String valid = """
            #define FLAG 1
            #define NUMBER 42
            #define WORD sizeof
            #if defined FLAG && defined(FLAG) && NUMBER == 42 && !WORD && !new
            int selected();
            #endif
            """;
        Files.writeString(temp.resolve("good.cpp"), valid);
        Files.writeString(temp.resolve("mixed.cpp"), valid + """
            #if static_cast<int>(1)
            #error named cast selected
            #endif
            #define BAD 0x
            #if BAD
            #error bad number selected
            #endif
            int tail();
            """);
        final var good = run("--language", "cpp03", "good.cpp");
        assertEquals(0, good.status(), good.error());
        final var mixed = run("--language", "cpp03", "mixed.cpp", "--json", "checked.json");
        assertEquals(1, mixed.status(), mixed.error());
        assertEquals(2, mixed.error().lines().count());
        assertTrue(mixed.error().contains("mixed.cpp:7:5: ERROR preprocessing.invalidCondition if"), mixed.error());
        assertTrue(mixed.error().contains("mixed.cpp:11:5: ERROR preprocessing.invalidCondition if"), mixed.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("checked.json")));
        assertEquals(List.of("selected", "tail"), ((TranslationUnit) graph.root()).functions().stream().map(f -> f.name()).toList());
    }
}
