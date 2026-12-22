/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DirectiveLifecycleIT extends CliTestSupport {
    @Test
    void packagedCliResolvesMultilineAliasAndLaterReplacementIndependently() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #define VALUE 16
            #if 0
            #define RESULT 0
            #elif VALUE
            #define RESULT VALUE
            #else
            #define RESULT 2
            #endif
            #define PASS(x)  x
            #define BRIDGE PASS
            int first() { return BRIDGE
            (RESULT); }
            #undef VALUE
            #define VALUE 9
            int second() { return RESULT; }
            """);
        final var result = run("--language", "cpp03", "main.cpp", "--json", "macros.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("macros.json")));
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of("first", "second"), functions.stream().map(f -> f.name()).toList());
        for (int i = 0; i < functions.size(); i++) {
            final var value = assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                functions.get(i).body().statements().getFirst()).expression().orElseThrow());
            assertEquals(List.of(16, 9).get(i).intValue(), value.value());
            final var outer = graph.edges(value).stream().filter(e -> e.relation() == Relation.HAS_MACRO_EXPANSION)
                .findFirst().orElseThrow().node();
            assertEquals(List.of("BRIDGE", "RESULT").get(i), graph.property(outer, Properties.NAME).orElseThrow());
            assertEquals(List.of(11, 15).get(i).intValue(), outer.fragment().orElseThrow().begin().line());
        }
    }
}
