/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class DefaultCallImportedFactsTest {
    private static final String SOURCE = "int f(int); int g(int a=f(1)); int f(int x){return x;}";
    @Test
    void malformedAndAbsentLookupCannotBecomeDefaultTargets() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.CALL_LOOKUP,AnalysisResult.DECLARATION_ENTITIES).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse(SOURCE);
            final var unit = assertInstanceOf(TranslationUnit.class,raw.root());
            final var prototype = unit.functions().getFirst();
            final var definition = unit.functions().getLast();
            final var call = written(raw);
            assertEquals(List.of(prototype),raw.callLookup(call).orElseThrow().candidates());
            assertTrue(targets(raw,call,Relation.DEFAULT_CALL_TARGET).isEmpty());
            final var valid = GraphPassGroup.run(raw,List.of(new ExpressionTypePass()),worker);
            assertEquals(List.of(prototype),targets(valid,call,Relation.DEFAULT_CALL_TARGET));
            assertTrue(targets(valid,call,Relation.CALLS).isEmpty());
            final var malformed = raw.edit().addEdge(call,definition,Relation.CALL_CANDIDATE).create();
            for (final var graph : List.of(malformed,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(malformed)))) {
                final var use = written(graph);
                assertTrue(graph.hasCallLookupFacts(use));
                assertTrue(graph.callLookup(use).isEmpty()); // A later occurrence plus mismatched count.
                final var result = GraphPassGroup.run(graph,List.of(new ExpressionTypePass()),worker);
                assertTrue(targets(result,use,Relation.DEFAULT_CALL_TARGET).isEmpty());
                assertTrue(targets(result,use,Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(result,use,Relation.CALLS).isEmpty());
            }
        }
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.DECLARATION_ENTITIES).build()); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse(SOURCE);
            final var use = written(raw);
            assertFalse(raw.hasCallLookupFacts(use));
            final var result = GraphPassGroup.run(raw,List.of(new ExpressionTypePass()),worker);
            assertTrue(targets(result,use,Relation.DEFAULT_CALL_TARGET).isEmpty());
            assertTrue(targets(result,use,Relation.HAS_TYPE).isEmpty());
            assertTrue(targets(result,use,Relation.CALLS).isEmpty());
        }
    }

    private static NamedCall written(final Graph graph) {
        return assertInstanceOf(NamedCall.class,((TranslationUnit)graph.root()).functions().get(1)
            .parameters().getFirst().defaultArgument().orElseThrow());
    }
    private static List<Node> targets(final Graph graph, final NamedCall use, final Relation relation) {
        return graph.edges(use).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }
}
