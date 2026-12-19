/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.3/3", title = "Concatenation by ##", missing = {
    "Check a generated nested paste invocation and retain its input lineage."
})
class CppPasteRescanStatementTest {
    @Test
    void resolvesPastedCallAndBothArgumentsAfterJson() throws Exception {
        final String source = """
            #define CAT(a,b) a ## b
            #define OBJECT 4 %:%: 2
            #define CHAIN(a,b,c) a ## b ## c
            void tile_step() {}
            int f() { CAT(tile,_step)(); return OBJECT + CHAIN(1,2,3); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var restored = com.kniazkov.cpg.algorithms.GraphDeserializer.deserializeOrThrow(
                com.kniazkov.cpg.algorithms.GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance)
                    .map(NamedCall.class::cast).findFirst().orElseThrow();
                assertEquals("tile_step", call.name());
                assertTrue(graph.edges(call).stream().anyMatch(e -> e.relation() == Relation.CALLS));
                assertEquals(List.of("_step", "tile"), graph.edges(call).stream()
                    .filter(e -> e.relation() == Relation.MACRO_ARGUMENT_ORIGIN)
                    .map(e -> CppMacroArgumentCountStatementTest.text(source, e.node())).sorted().toList());
                assertEquals(List.of(42, 123), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
            }
        }
    }

    @Test
    void onePasteDiagnosticLeavesFollowingDeclaration() {
        final String source = """
            #define CAT(a,b) a ## b
            int bad() { return CAT(+,*); }
            int tail() { return 9; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var errors = DiagnosticCollector.collect(graph);
            assertEquals(List.of("preprocessing.invalidTokenPaste"), errors.stream().map(e -> e.code()).toList());
            assertEquals(List.of(9), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
        }
    }
}
