/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MacroBindingVectorsIT extends CliTestSupport {
    @Test
    void packagedCliRetainsBothArgumentsAndHandlesAnArgumentThatExpandsToNothing() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #define SAME(x,y) x + y
            #define SAME(x,y) x   +   y
            #define EMPTY
            #define KEEP(x,y) x y
            int first() { return SAME(4, 5); }
            int second() { return KEEP(8, EMPTY); }
            """);
        final var result = run("--language", "cpp03", "main.cpp", "--json", "macros.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("macros.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var functions = ((TranslationUnit) graph.root()).functions();
        final var addition = assertInstanceOf(Addition.class, assertInstanceOf(Return.class,
            functions.getFirst().body().statements().getFirst()).expression().orElseThrow());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, addition.left()).value());
        assertEquals(5, assertInstanceOf(IntegerLiteral.class, addition.right()).value());
        final var value = assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
            functions.getLast().body().statements().getFirst()).expression().orElseThrow());
        assertEquals(8, value.value());
        final var expansion = graph.edges(value).stream().filter(e -> e.relation() == Relation.HAS_MACRO_EXPANSION)
            .findFirst().orElseThrow().node();
        assertEquals("KEEP", graph.property(expansion, Properties.NAME).orElseThrow());
        assertEquals(List.of("EMPTY"), graph.edges(expansion).stream().filter(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)
            .map(e -> graph.property(e.node(), Properties.NAME).orElseThrow()).toList());
    }
}
