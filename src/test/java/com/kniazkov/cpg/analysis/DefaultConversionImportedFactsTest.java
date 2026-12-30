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
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class DefaultConversionImportedFactsTest {
    @Test
    void reanalysisDoesNotDuplicateOrRepairStoredApplications() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE).build()); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("double f(double a=1);");
            final var parameter = site(raw);
            final var original = targets(raw,parameter,Relation.HAS_CONVERSION);
            assertEquals(1,original.size());
            final var contradictory = raw.edit().addEdge(parameter,new ImplicitConversion(null),Relation.HAS_CONVERSION).create();
            for (final var previous : List.of(raw,contradictory)) {
                final var copy = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(previous));
                for (final var graph : List.of(previous,copy)) {
                    final var use = site(graph);
                    final var before = targets(graph,use,Relation.HAS_CONVERSION);
                    assertEquals(previous == raw ? 1 : 2,before.size());
                    final var after = GraphPassGroup.run(graph,List.of(new InitializerConversionPass()),worker);
                    // Relation edges are unordered; require exact target identities
                    // and cardinality, and every original graph fact unchanged.
                    final var retained = targets(after,use,Relation.HAS_CONVERSION);
                    assertEquals(before.size(),retained.size());
                    assertEquals(Set.copyOf(before),Set.copyOf(retained));
                    assertEquals(graph.nodes(),after.nodes());
                    for (final Node node : graph.nodes()) {
                        assertEquals(graph.edges(node),after.edges(node));
                        assertEquals(graph.properties(node),after.properties(node));
                    }
                }
            }
        }
    }

    @Test
    void aPersistedTypeWithoutConsistentDefaultCallTargetCannotProveAConversion() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.CALLS).build()); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(); int wrong(); double g(double a=f());");
            final var unit = assertInstanceOf(TranslationUnit.class,raw.root());
            final var parameter = unit.functions().getLast().parameters().getFirst();
            final var call = parameter.defaultArgument().orElseThrow();
            assertEquals(List.of(unit.functions().getFirst()),targets(raw,call,Relation.DEFAULT_CALL_TARGET));
            assertTrue(targets(raw,parameter,Relation.HAS_CONVERSION).isEmpty());
            final var checked = GraphPassGroup.run(raw,List.of(new InitializerConversionPass()),worker);
            assertEquals(1,targets(checked,parameter,Relation.HAS_CONVERSION).size());

            final var malformed = raw.edit().addEdge(call,unit.functions().get(1),Relation.DEFAULT_CALL_TARGET).create();
            for (final var graph : List.of(malformed,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(malformed)))) {
                final var p = ((TranslationUnit)graph.root()).functions().getLast().parameters().getFirst();
                assertEquals(2,targets(graph,p.defaultArgument().orElseThrow(),Relation.DEFAULT_CALL_TARGET).size());
                assertEquals(1,targets(graph,p.defaultArgument().orElseThrow(),Relation.HAS_TYPE).size());
                final var result = GraphPassGroup.run(graph,List.of(new InitializerConversionPass()),worker);
                assertTrue(targets(result,p,Relation.HAS_CONVERSION).isEmpty());
                assertEquals(graph.nodes(),result.nodes());
            }
        }
    }

    private static Parameter site(final Graph graph) {
        return ((TranslationUnit)graph.root()).functions().getFirst().parameters().getFirst();
    }
    private static List<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }
}
