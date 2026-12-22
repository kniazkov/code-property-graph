/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.ConditionOperand;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConditionalTokensIT extends CliTestSupport {
    @Test
    void packagedCliPreservesCharacterValueSpellingAndPhysicalPosition() throws Exception {
        final String source = """
            #if '\\377ABC' == -12500413 && L'a\\U0001F600' == 128512
            int selected();
            #endif
            """;
        Files.writeString(temp.resolve("characters.cpp"), source);
        final var result = run("--language", "cpp03", "characters.cpp", "--json", "characters.json");
        assertEquals(0, result.status(), result.error());
        assertTrue(result.error().isEmpty(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("characters.json")));
        assertEquals("selected", ((TranslationUnit) graph.root()).functions().getFirst().name());
        final var operands = graph.nodes().stream().filter(ConditionOperand.class::isInstance)
            .map(ConditionOperand.class::cast).filter(node -> node.kind().endsWith("Character")
                || node.kind().equals("character"))
            .sorted(java.util.Comparator.comparingInt(node -> node.range().begin().column())).toList();
        assertEquals(List.of("'\\377ABC'", "L'a\\U0001F600'"),
            operands.stream().map(ConditionOperand::spelling).toList());
        assertEquals(List.of("character", "wideCharacter"), operands.stream().map(ConditionOperand::kind).toList());
        assertEquals(List.of("-12500413", "128512"), operands.stream().map(node -> node.value().toString()).toList());
        assertEquals(List.of(5, 31), operands.stream().map(node -> node.range().begin().column()).toList());
        assertTrue(operands.stream().allMatch(node -> node.range().begin().line() == 1 && !node.unsigned()));
    }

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
