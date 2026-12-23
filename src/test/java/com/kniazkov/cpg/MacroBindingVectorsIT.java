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
    void packagedCliRescansPlainAndMixedGeneratedInvocations() throws Exception {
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
            #define BOTH(x) #x, x
            #define PAIR BOTH(N)
            #define MIX2(x,y) x + 1 ## y
            #define FORMED MIX2(N,6)
            int direct() { return DIRECT; }
            int nested() { return WRAP(DIRECT); }
            int mixed() { return WRAP(GENERATED); }
            const char* rawString() { return RAW_STR; }
            int rawPaste() { return RAW_CAT; }
            int use(const char *, int);
            int strings() { return use(PAIR); }
            int formed() { return FORMED; }
            int directMixed() { return GENERATED; }
            """);
        final var result = run("--language", "cpp03", "generated.cpp", "--json", "generated.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("generated.json")));
        final var functions = ((TranslationUnit) graph.root()).functions().stream()
            .filter(function -> function.bodyOptional().isPresent()).toList();
        assertEquals(List.of("direct", "nested", "mixed", "rawString", "rawPaste", "strings", "formed", "directMixed"),
            functions.stream().map(Function::name).toList());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, returned(functions.get(0))).value());
        final var group = assertInstanceOf(Grouping.class, returned(functions.get(1)));
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, group.expression()).value());
        final var mixed = assertInstanceOf(Addition.class, assertInstanceOf(Grouping.class,
            returned(functions.get(2))).expression());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, mixed.left()).value());
        assertEquals(16, assertInstanceOf(IntegerLiteral.class, mixed.right()).value());
        assertEquals("N", assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class, returned(functions.get(3))).value());
        assertEquals(16, assertInstanceOf(IntegerLiteral.class, returned(functions.get(4))).value());
        final var call = assertInstanceOf(com.kniazkov.cpg.tree.NamedCall.class, returned(functions.get(5)));
        assertEquals("N", assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class, call.arguments().get(0)).value());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, call.arguments().get(1)).value());
        for (int index = 6; index <= 7; index++) {
            final var addition = assertInstanceOf(Addition.class, returned(functions.get(index)));
            assertEquals(4, assertInstanceOf(IntegerLiteral.class, addition.left()).value());
            assertEquals(16, assertInstanceOf(IntegerLiteral.class, addition.right()).value());
        }
    }

    private static Expression returned(final Function function) {
        return assertInstanceOf(Return.class, function.body().statements().getFirst()).expression().orElseThrow();
    }
}
