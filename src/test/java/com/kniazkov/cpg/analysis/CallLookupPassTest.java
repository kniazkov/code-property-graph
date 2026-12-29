/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class CallLookupPassTest {
    @Test
    void invalidImportedScopeStatusCountOrLateCandidateNeverFallsBackToSelection() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(int); int g(){return f(1);} int f(double);");
            final var unit = assertInstanceOf(TranslationUnit.class,raw.root());
            final var f = unit.functions().getFirst();
            final var g = unit.functions().get(1);
            final var late = unit.functions().getLast();
            final var call = call(g);
            final var global = raw.scope(unit).orElseThrow();
            assertFalse(raw.hasCallLookupFacts(call));
            final var valid = GraphPassGroup.run(raw,List.of(new CallLookupPass()),worker);
            assertEquals(List.of(f),valid.callLookup(call).orElseThrow().candidates());
            final var stillValid = GraphPassGroup.run(valid,List.of(new CallLookupPass()),worker);
            assertEquals(valid.callLookup(call),stillValid.callLookup(call));
            final var typePass = new ExpressionTypePass(null,true,true);
            final var resolved = GraphPassGroup.run(valid,List.of(typePass),worker);
            assertTrue(resolved.edges(call).stream().anyMatch(edge -> edge.relation() == Relation.CALLS && edge.node() == f));

            final var missingStatus = raw.edit().addEdge(call,global,Relation.CALL_LOOKUP_SCOPE).create();
            final var badStatus = raw.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"INVALID")
                .addProperty(call,Properties.CALL_CANDIDATE_COUNT,0).create();
            final var missingCount = raw.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"FOUND")
                .addEdge(call,global,Relation.CALL_LOOKUP_SCOPE).addEdge(call,f,Relation.CALL_CANDIDATE).create();
            final var badCount = raw.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"FOUND")
                .addProperty(call,Properties.CALL_CANDIDATE_COUNT,2)
                .addEdge(call,global,Relation.CALL_LOOKUP_SCOPE).addEdge(call,f,Relation.CALL_CANDIDATE).create();
            final var wrongScope = raw.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"FOUND")
                .addProperty(call,Properties.CALL_CANDIDATE_COUNT,1)
                .addEdge(call,raw.scope(g).orElseThrow(),Relation.CALL_LOOKUP_SCOPE)
                .addEdge(call,f,Relation.CALL_CANDIDATE).create();
            final var wrongEndpoint = raw.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"FOUND")
                .addProperty(call,Properties.CALL_CANDIDATE_COUNT,1)
                .addEdge(call,global,Relation.CALL_LOOKUP_SCOPE)
                .addEdge(call,call,Relation.CALL_CANDIDATE).create();
            final var lateCandidate = raw.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"FOUND")
                .addProperty(call,Properties.CALL_CANDIDATE_COUNT,1)
                .addEdge(call,global,Relation.CALL_LOOKUP_SCOPE)
                .addEdge(call,late,Relation.CALL_CANDIDATE).create();
            final var multipleScopes = valid.edit().addEdge(call,raw.scope(g).orElseThrow(),Relation.CALL_LOOKUP_SCOPE).create();
            for (final var malformed : List.of(missingStatus,badStatus,missingCount,badCount,wrongScope,wrongEndpoint,lateCandidate,multipleScopes)) {
                final var copy = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(malformed));
                for (final var graph : List.of(malformed,copy)) {
                    final var occurrence = call(assertInstanceOf(TranslationUnit.class,graph.root()).functions().get(1));
                    assertTrue(graph.hasCallLookupFacts(occurrence));
                    assertTrue(graph.callLookup(occurrence).isEmpty());
                    final var checked = GraphPassGroup.run(graph,List.of(new CallLookupPass(),typePass),worker);
                    assertTrue(checked.callLookup(occurrence).isEmpty());
                    assertTrue(checked.edges(occurrence).stream().noneMatch(edge -> edge.relation() == Relation.CALLS
                        || edge.relation() == Relation.HAS_TYPE));
                }
            }
        }
    }

    @Test
    void incomparableDeclarationPointPreventsPartialCandidateSetAndFallback() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parseProject(List.of(new StringSource("a.cpp","int f(int); int g(){return f(1);}"),
                new StringSource("b.cpp","int f(double);")));
            final var units = assertInstanceOf(Project.class,raw.root()).translationUnits();
            final var scope = raw.scope(units.getFirst()).orElseThrow();
            final var call = call(units.getFirst().functions().getLast());
            final var foreign = units.getLast().functions().getFirst();
            // This deliberately inconsistent declaration index cannot prove
            // relative token order across different translation units.
            final var mixed = raw.edit().addEdge(scope,foreign,Relation.DECLARES).create();
            final var checked = GraphPassGroup.run(mixed,List.of(new CallLookupPass()),worker);
            final var result = checked.callLookup(call).orElseThrow();
            assertEquals(CallLookupResult.Status.UNPROVEN,result.status());
            assertSame(scope,result.scope().orElseThrow());
            assertTrue(result.candidates().isEmpty());
            assertTrue(checked.edges(call).stream().noneMatch(edge -> edge.relation() == Relation.CALL_CANDIDATE
                || edge.relation() == Relation.CALLS));
        }
    }

    @Test
    void absentFactsForOneCallInPartiallyIndexedPreparedGraphDoNotEnableFallback() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(int); int g(){return f(1);} int h(){return f(2);}");
            final var unit = assertInstanceOf(TranslationUnit.class,raw.root());
            final var f = unit.functions().getFirst();
            final var g = call(unit.functions().get(1));
            final var h = call(unit.functions().getLast());
            final var scope = raw.scope(unit).orElseThrow();
            final var partial = raw.edit().addProperty(g,Properties.CALL_LOOKUP_STATUS,"FOUND")
                .addProperty(g,Properties.CALL_CANDIDATE_COUNT,1)
                .addEdge(g,scope,Relation.CALL_LOOKUP_SCOPE)
                .addEdge(g,f,Relation.CALL_CANDIDATE).create();
            final var result = GraphPassGroup.run(partial,List.of(new ExpressionTypePass(null,true,true)),worker);
            assertTrue(result.edges(g).stream().anyMatch(edge -> edge.relation() == Relation.CALLS && edge.node() == f));
            assertTrue(result.edges(h).stream().noneMatch(edge -> edge.relation() == Relation.CALLS));
        }
    }

    @Test
    void importedCountCannotConcealAnotherVisibleCandidateOrCloserShadow() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(int); int f(double); int g(){return f(1);} int h(){int f;return f(1);}");
            final var unit = assertInstanceOf(TranslationUnit.class,raw.root());
            final var f = unit.functions().getFirst();
            final var global = raw.scope(unit).orElseThrow();
            final var g = call(unit.functions().get(2));
            final var h = call(unit.functions().getLast());
            final var builder = raw.edit();
            for (final var occurrence : List.of(g,h)) {
                builder.addProperty(occurrence,Properties.CALL_LOOKUP_STATUS,"FOUND")
                    .addProperty(occurrence,Properties.CALL_CANDIDATE_COUNT,1)
                    .addEdge(occurrence,global,Relation.CALL_LOOKUP_SCOPE)
                    .addEdge(occurrence,f,Relation.CALL_CANDIDATE);
            }
            final var incomplete = builder.create();
            assertTrue(incomplete.callLookup(g).isEmpty());
            assertTrue(incomplete.callLookup(h).isEmpty());
            final var result = GraphPassGroup.run(incomplete,List.of(new ExpressionTypePass(null,true,true)),worker);
            assertTrue(result.edges(g).stream().noneMatch(edge -> edge.relation() == Relation.CALLS));
            assertTrue(result.edges(h).stream().noneMatch(edge -> edge.relation() == Relation.CALLS));
        }
    }

    private static NamedCall call(final Function function) {
        final var statement = assertInstanceOf(Return.class,function.body().statements().getLast());
        return assertInstanceOf(NamedCall.class,statement.expression().orElseThrow());
    }
}
