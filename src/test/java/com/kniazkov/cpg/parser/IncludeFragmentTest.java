/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IncludeFragmentTest {
    @Test
    void mixedExpressionHasNoSpanButReturnAndChildrenDoInBothOrders() throws Exception {
        final var options = ParserConfiguration.builder(Language.CPP03).sourceProvider(SourceProvider.inMemory(Map.of(
            "src/forward.h", "#include \"one.h\"\n", "src/one.h", "1\n"))).build();
        try (var parser = new Parser(options)) {
            for (final boolean flipped : new boolean[] {false, true}) {
                final var code = flipped ? "int inc(int x) {\nreturn\n#include \"forward.h\"\n+ x;\n}"
                    : "int inc(int x) {\nreturn x +\n#include \"forward.h\"\n;\n}";
                final var g = parser.parse(new StringSource("src/inc.cpp", code));
                check(g, flipped, true);
                final var json = GraphSerializer.serialize(g);
                check(GraphDeserializer.deserializeOrThrow(json), flipped, false);
            }
        }
    }

    @Test
    void parentCanRecoverItsOwnSpanAndZeroLengthErrorsStayDistinct() {
        final var config = ParserConfiguration.builder(Language.CPP03).sourceProvider(SourceProvider.inMemory(Map.of(
            "src/one.h", "/* 😀 */1"))).build();
        try (var parser = new Parser(config)) {
            final var root = (TranslationUnit) parser.parse(new StringSource("src/inc.cpp", """
                int inc(int x) {
                  return x +
                #include "one.h"
                  + x;
                }
                """)).root();
            final var returning = (Return) root.functions().getFirst().body().statements().getFirst();
            final var outer = (Addition) returning.expression().orElseThrow();
            assertEquals("src/inc.cpp", outer.fragment().orElseThrow().source().name());
            final var inner = (Addition) outer.left();
            assertTrue(inner.fragment().isEmpty());
            final var header = inner.right().fragment().orElseThrow();
            assertEquals(8, header.begin().offset());
            assertEquals("1", header.source().text(header));

            final var malformed = (TranslationUnit) parser.parse("int f() { return 1 + ; }").root();
            final var broken = (Return) malformed.functions().getFirst().body().statements().getFirst();
            final var missing = ((Addition) broken.expression().orElseThrow()).right().fragment().orElseThrow();
            assertEquals(missing.begin().offset(), missing.end().offset());
        }
    }

    private static void check(final Graph graph, final boolean flipped, final boolean texts) {
        final var function = ((TranslationUnit) graph.root()).functions().getFirst();
        final var returning = (Return) function.body().statements().getFirst();
        assertEquals("src/inc.cpp", returning.fragment().orElseThrow().source().name());
        final var add = (Addition) returning.expression().orElseThrow();
        assertTrue(add.fragment().isEmpty());
        final var x = flipped ? add.right() : add.left();
        final var literal = flipped ? add.left() : add.right();
        assertEquals("src/inc.cpp", x.fragment().orElseThrow().source().name());
        final var one = literal.fragment().orElseThrow();
        assertEquals("src/one.h", one.source().name());
        assertEquals(0, one.begin().offset());
        assertEquals(1, one.end().offset());
        if (texts) {
            assertEquals("1", one.source().text(one));
        }
        assertTrue(graph.edges(x).stream().anyMatch(edge -> edge.relation() == Relation.REFERS_TO
            && edge.node() == function.parameters().getFirst()));
        final var inner = graph.edges(literal).stream().filter(edge -> edge.relation() == Relation.FROM_INCLUDE)
            .findFirst().orElseThrow().node();
        assertEquals(1, graph.incoming(inner, Relation.HAS_NESTED_INCLUDE).size());
    }
}
