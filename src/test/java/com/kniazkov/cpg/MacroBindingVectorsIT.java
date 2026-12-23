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
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Grouping;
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
    @Test
    void packagedCliRescansPlainGeneratedInvocationsAndDoesNotPretendToSupportMixedOperands() throws Exception {
        Files.writeString(temp.resolve("generated.cpp"), """
            #define N 4
            #define PLAIN(x) x
            #define DIRECT PLAIN(N)
            #define WRAP(x) (x)
            #define pN 16
            #define p4 99
            #define MIX(x) x + p ## x
            #define GENERATED MIX(N)
            #define STR(x) #x
            #define RAW_STR STR(N)
            #define CAT(a,b) a ## b
            #define RAW_CAT CAT(p,N)
            int direct() { return DIRECT; }
            int nested() { return WRAP(DIRECT); }
            int deferred() { return WRAP(GENERATED); }
            const char* rawString() { return RAW_STR; }
            int rawPaste() { return RAW_CAT; }
            """);
        final var result = run("--language", "cpp03", "generated.cpp", "--json", "generated.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("generated.json")));
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of("direct", "nested", "deferred", "rawString", "rawPaste"),
            functions.stream().map(Function::name).toList());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, returned(functions.get(0))).value());
        final var group = assertInstanceOf(Grouping.class, returned(functions.get(1)));
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, group.expression()).value());
        assertInstanceOf(com.kniazkov.cpg.tree.PendingMacroExpression.class, returned(functions.get(2)));
        assertEquals("N", assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class, returned(functions.get(3))).value());
        assertEquals(16, assertInstanceOf(IntegerLiteral.class, returned(functions.get(4))).value());
    }

    private static Expression returned(final Function function) {
        return assertInstanceOf(Return.class, function.body().statements().getFirst()).expression().orElseThrow();
    }
}
