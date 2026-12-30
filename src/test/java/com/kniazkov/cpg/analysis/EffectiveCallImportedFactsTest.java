/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.DefaultApplication;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class EffectiveCallImportedFactsTest {
    @Test
    void completeActualApplicationsAreIdempotentAfterImport() throws Exception {
        try (var parser = new Parser(Language.CPP03); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(int=1); int run(){return f()+f(2);}");
            for (final var graph : variants(raw)) {
                final var call = calls(graph,"f").getFirst();
                final var application = assertInstanceOf(EffectiveArguments.Defaulted.class,
                    graph.effectiveArguments(call).orElseThrow().slots().getFirst()).application();
                final var result = GraphPassGroup.run(graph,List.of(producer()),worker);
                assertUnchanged(graph,result);
                assertSame(application,assertInstanceOf(EffectiveArguments.Defaulted.class,
                    result.effectiveArguments(call).orElseThrow().slots().getFirst()).application());
            }
        }
    }

    @Test
    void preparedClaimsAndMalformedLookupTargetsAndTypesAreNeverRepaired() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE,AnalysisResult.CALL_LOOKUP,AnalysisResult.DECLARATION_ENTITIES,
                AnalysisResult.DEFAULT_ARGUMENTS).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(int=1); int run(){return f();} int f(int x){return x;} double other();");
            final var call = calls(raw,"f").getFirst();
            final var fs = functions(raw,"f");
            final var f = fs.getFirst();
            final var p = f.parameters().getFirst();
            final var source = p.defaultArgument().orElseThrow();
            final var type = InitializerConversionPass.knownType(raw,p);
            final var app = new DefaultApplication(source.fragment().orElseThrow(),0);
            final var prepared = raw.edit().addProperty(call,Properties.EFFECTIVE_ARGUMENT_STATUS,"COMPLETE")
                .addProperty(call,Properties.EFFECTIVE_ARGUMENT_COUNT,1).addEdge(call,f,Relation.EFFECTIVE_TARGET)
                .addEdge(call,app,Relation.HAS_DEFAULT_APPLICATION).addEdge(app,p,Relation.APPLICATION_PARAMETER)
                .addEdge(app,source,Relation.APPLICATION_EXPRESSION).addEdge(app,type,Relation.HAS_TYPE).create();
            assertTrue(prepared.effectiveArguments(call).isPresent());
            assertTrue(targets(prepared,call,Relation.CALLS).isEmpty());
            final var malformed = prepared.edit().addEdge(call,new DefaultApplication(null,0),Relation.HAS_DEFAULT_APPLICATION).create();
            final var unproven = raw.edit().addProperty(call,Properties.EFFECTIVE_ARGUMENT_STATUS,"UNPROVEN")
                .addProperty(call,Properties.EFFECTIVE_ARGUMENT_COUNT,0).create();
            final var lateLookup = raw.edit().addEdge(call,fs.getLast(),Relation.CALL_CANDIDATE).create();
            final var wrongTarget = raw.edit().addEdge(call,fs.getLast(),Relation.CALLS).create();
            final var wrongType = raw.edit().addEdge(call,InitializerConversionPass.knownType(raw,functions(raw,"other").getFirst()),Relation.HAS_TYPE).create();
            for (final var imported : List.of(prepared,malformed,unproven,lateLookup,wrongTarget,wrongType)) {
                for (final var graph : variants(imported)) {
                    final var result = GraphPassGroup.run(graph,List.of(producer()),worker);
                    assertUnchanged(graph,result);
                }
            }
        }
    }

    @Test
    void legacyStandaloneTypingRetainsExplicitSelectionWithoutNewProducer() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE,AnalysisResult.CALL_LOOKUP,AnalysisResult.DECLARATION_ENTITIES).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(int=1); int run(){return f()+f(2);}");
            final var calls = calls(raw,"f");
            final var legacy = GraphPassGroup.run(raw,List.of(new ExpressionTypePass(null,true,true,true)),worker);
            assertTrue(targets(legacy,calls.getFirst(),Relation.CALLS).isEmpty());
            assertEquals(List.of(functions(raw,"f").getFirst()),targets(legacy,calls.getLast(),Relation.CALLS));
            assertTrue(calls.stream().noneMatch(legacy::hasEffectiveArgumentFacts));
        }
    }

    private static ExpressionTypePass producer() {
        return new ExpressionTypePass(null,true,true,true,ExpressionTypePass.PhaseSelection.ORDINARY,true);
    }

    private static void assertUnchanged(final Graph graph,final Graph result) {
        assertSame(graph.root(),result.root());
        assertEquals(graph.nodes(),result.nodes());
        for (final Node node : graph.nodes()) {
            assertEquals(graph.edges(node),result.edges(node));
            assertEquals(graph.properties(node),result.properties(node));
        }
    }

    private static List<Graph> variants(final Graph raw) throws Exception {
        return List.of(raw,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(raw)));
    }

    private static List<NamedCall> calls(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(c -> c.name().equals(name)).sorted(Comparator.comparingInt(c -> c.fragment().orElseThrow().begin().offset())).toList();
    }

    private static List<Function> functions(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name)).sorted(Comparator.comparingInt(f -> f.fragment().orElseThrow().begin().offset())).toList();
    }

    private static List<Node> targets(final Graph graph,final Node source,final Relation relation) {
        return graph.edges(source).stream().filter(e -> e.relation()==relation).map(e -> e.node()).toList();
    }
}
