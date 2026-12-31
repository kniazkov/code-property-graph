/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.GraphPassGroup;
import com.kniazkov.cpg.analysis.dataflow.ComputedDataFlowPass;
import com.kniazkov.cpg.analysis.dataflow.DataFlowPass;
import com.kniazkov.cpg.analysis.dataflow.DirectCallFlow;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutionException;
import org.junit.jupiter.api.Test;

class CppEffectiveDefaultDataFlowTest {
    @Test
    void repeatedOmittedCallsHaveIndependentOpaqueValuesAndWrittenControl() throws Exception {
        final String source = "int next(); int f(int x=next()){return x;} int run(){return f()+f(2)+f();}";
        for (final var selected : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.DFG),
            List.of(AnalysisResult.DFG,AnalysisResult.HAS_TYPE),List.of(AnalysisResult.CFG,AnalysisResult.CALLS),
            List.of(AnalysisResult.CALLS,AnalysisResult.HAS_TYPE))) {
            final var builder = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) builder.analysis(selected.toArray(AnalysisResult[]::new));
            final boolean flows = selected.isEmpty() || selected.contains(AnalysisResult.DFG);
            try (var parser = new Parser(builder.build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var f = function(graph,"f");
                    final var caller = function(graph,"run");
                    final var uses = calls(graph,"f");
                    final var apps = new HashSet<DefaultApplication>();
                    for (final var use : List.of(uses.getFirst(),uses.getLast())) {
                        final var slot = defaultSlot(graph,use,0);
                        assertTrue(apps.add(slot.application()));
                        assertOpaqueFlow(graph,use,slot,f,flows);
                        if (flows) {
                            final var boundary = DirectCallFlow.forCall(graph,caller,use).orElseThrow();
                            assertEquals(List.of(Set.of(slot.application())),boundary.arguments());
                            assertEquals(Set.of(slot.application()),boundary.resultSources());
                        }
                        assertTrue(graph.edges(slot.source()).stream().noneMatch(e -> e.relation().isDataFlow()));
                        assertTrue(graph.incoming(slot.source(),Relation.DFG_RETURN).isEmpty());
                        assertTrue(targets(graph,slot.source(),Relation.CALLS).isEmpty());
                        assertEquals(List.of(function(graph,"next")),targets(graph,slot.source(),Relation.DEFAULT_CALL_TARGET));
                    }
                    assertEquals(2,apps.size());
                    final var explicit = uses.get(1);
                    assertTrue(targets(graph,explicit,Relation.HAS_DEFAULT_APPLICATION).isEmpty());
                    final var written = explicit.arguments().getFirst();
                    if (flows) {
                        final var formal = target(graph,written,Relation.DFG_ARGUMENT);
                        assertEquals(List.of(explicit),targets(graph,formal,Relation.FLOW_CALL));
                        assertEquals(List.of(f.parameters().getFirst()),targets(graph,formal,Relation.FLOW_ORIGIN));
                        assertEquals(Set.of(written),DirectCallFlow.forCall(graph,caller,explicit).orElseThrow().resultSources());
                    }
                }
            }
        }
    }

    @Test
    void mixedAndConvertedSlotsUseActualFormalPositionWithoutReadingDeclarationOrCallerState() throws Exception {
        final String source = "int global; int next(); double f(int a,double b=next(),int c=global,const int *p=&global)"
            + "{return b;} double run(){int global=3; return f(1);}";
        for (final var selected : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.DFG,AnalysisResult.HAS_TYPE),
            List.of(AnalysisResult.DFG))) {
            final var builder = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) builder.analysis(selected.toArray(AnalysisResult[]::new));
            try (var parser = new Parser(builder.build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var call = calls(graph,"f").getFirst();
                    final var f = function(graph,"f");
                    if (selected.equals(List.of(AnalysisResult.DFG))) {
                        assertEquals(EffectiveArguments.Status.UNPROVEN,graph.effectiveArguments(call).orElseThrow().status());
                        assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
                        continue;
                    }
                    final var a = call.arguments().getFirst();
                    final var b = defaultSlot(graph,call,1);
                    final var c = defaultSlot(graph,call,2);
                    final var p = defaultSlot(graph,call,3);
                    assertTrue(b.conversion().isPresent());
                    assertTrue(c.conversion().isEmpty());
                    assertTrue(p.conversion().isPresent());
                    for (final var slot : List.of(b,c,p)) {
                        final var formal = target(graph,slot.application(),Relation.DFG_ARGUMENT);
                        assertEquals(List.of(f.parameters().get(slot.position())),targets(graph,formal,Relation.FLOW_ORIGIN));
                        assertEquals(List.of(call),targets(graph,formal,Relation.FLOW_CALL));
                        assertTrue(graph.edges(slot.source()).stream().noneMatch(e -> e.relation().isDataFlow()));
                    }
                    final var explicit = target(graph,a,Relation.DFG_ARGUMENT);
                    assertEquals(List.of(f.parameters().getFirst()),targets(graph,explicit,Relation.FLOW_ORIGIN));
                    final var boundary = DirectCallFlow.forCall(graph,function(graph,"run"),call).orElseThrow();
                    assertEquals(List.of(Set.of(a),Set.of(b.application()),Set.of(c.application()),Set.of(p.application())),boundary.arguments());
                    assertEquals(Set.of(b.application()),boundary.resultSources());
                    assertOpaqueFlow(graph,call,b,f,true);
                    assertTrue(targets(graph,c.application(),Relation.DFG_RETURN).isEmpty());
                    assertTrue(targets(graph,p.application(),Relation.DFG_RETURN).isEmpty());
                }
            }
        }
    }

    @Test
    void prototypesAndRecursiveOccurrencesNeverBorrowAnotherBodyOrDefaultValue() throws Exception {
        final String source = "int f(int=1); int before(){return f();} int f(int x){return x;} "
            + "int recur(int x=1){if(x)return recur();return x;} int run(){return recur();}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var prototype = calls(graph,"f").getFirst();
                final var recurse = calls(graph,"recur").getFirst();
                final var actual = calls(graph,"recur").getLast();
                for (final var call : List.of(prototype,recurse)) {
                    final var slot = defaultSlot(graph,call,0);
                    assertTrue(targets(graph,slot.application(),Relation.DFG_ARGUMENT).isEmpty());
                    assertTrue(targets(graph,slot.application(),Relation.DFG_RETURN).isEmpty());
                    assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
                }
                final var opaque = defaultSlot(graph,actual,0).application();
                final var boundary = DirectCallFlow.forCall(graph,function(graph,"run"),actual).orElseThrow();
                assertEquals(Set.of(opaque,recurse),boundary.resultSources());
                assertFalse(boundary.resultSources().contains(defaultSlot(graph,recurse,0).application()));
            }
        }
    }

    @Test
    void malformedImportedContextCannotCreateOpaqueFlowOrGenericDetachedEndpoint() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.CFG,AnalysisResult.CALLS,AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int next(); int f(int x=next()){return x;} int other(){return 2;} int run(){return f()+other();}");
            for (final var graph : variants(raw)) {
                final var f = function(graph,"f");
                final var call = calls(graph,"f").getFirst();
                final var run = function(graph,"run");
                final var slot = defaultSlot(graph,call,0);
                final var context = graph.incoming(call,Relation.CFG_DEFAULT_CALL).iterator().next();
                final var other = function(graph,"other");
                final var malformed = List.of(
                    graph.edit().addEdge(context,other,Relation.CFG_DEFAULT_CALL_TARGET).create(),
                    graph.edit().addEdge(context,call,Relation.CFG_DEFAULT_ORIGIN).create(),
                    graph.edit().addEdge(new DefaultEvaluation(null),slot.application(),Relation.CFG_DEFAULT_APPLICATION).create(),
                    graph.edit().addEdge(context,other,Relation.CFG_NEXT).create(),
                    graph.edit().addEdge(context,slot.source(),Relation.CFG_EVALUATES).create(),
                    graph.edit().addEdge(context,slot.source(),Relation.DFG_RETURN).create());
                for (final var bad : malformed) {
                    assertTrue(DirectCallFlow.forCall(bad,run,call).isEmpty());
                    final var result = GraphPassGroup.run(bad,List.of(new ComputedDataFlowPass()),worker);
                    assertTrue(targets(result,slot.application(),Relation.DFG_ARGUMENT).isEmpty());
                    assertTrue(targets(result,slot.application(),Relation.DFG_RETURN).isEmpty());
                }
                final var good = GraphPassGroup.run(graph,List.of(new ComputedDataFlowPass()),worker);
                assertOpaqueFlow(good,call,slot,f,true);
                final var value = DataFlowPass.Endpoint.valueSource(slot.application());
                final var syntax = DataFlowPass.Endpoint.syntax(call);
                assertThrows(IllegalArgumentException.class,() -> new DataFlowPass.Fact(value,syntax,Relation.DFG_READ));
                assertThrows(IllegalArgumentException.class,() -> new DataFlowPass.Fact(syntax,value,Relation.DFG_RETURN));
                final var invalid = new DataFlowPass.Fact(value,syntax,Relation.DFG_ARGUMENT);
                final var failure = assertThrows(ExecutionException.class,
                    () -> GraphPassGroup.run(graph,List.of(new DataFlowPass(List.of(invalid))),worker));
                assertInstanceOf(IllegalArgumentException.class,failure.getCause());
                final var otherCall = calls(graph,"other").getFirst();
                final var foreignReturn = (Return) other.body().statements().getFirst();
                final var foreign = new DataFlowPass.Fact(value,new DataFlowPass.Endpoint(foreignReturn,otherCall,null),Relation.DFG_RETURN);
                final var rejected = assertThrows(ExecutionException.class,
                    () -> GraphPassGroup.run(graph,List.of(new DataFlowPass(List.of(foreign))),worker));
                assertInstanceOf(IllegalArgumentException.class,rejected.getCause());
            }
        }
    }

    static void assertOpaqueFlow(final Graph graph, final NamedCall call, final EffectiveArguments.Defaulted slot,
                                 final Function targetFunction, final boolean flows) {
        final var application = slot.application();
        assertTrue(graph.incoming(application,Relation.DFG_ARGUMENT).isEmpty());
        assertTrue(graph.incoming(application,Relation.DFG_RETURN).isEmpty());
        assertTrue(graph.incoming(application,Relation.DFG_READ).isEmpty());
        assertTrue(graph.edges(application).stream().noneMatch(e -> e.relation()==Relation.CALLS
            || e.relation()==Relation.CFG_NEXT || e.relation()==Relation.CFG_EVALUATES
            || e.relation().isDataFlow() && e.relation()!=Relation.DFG_ARGUMENT && e.relation()!=Relation.DFG_RETURN));
        if (!flows) {
            assertTrue(targets(graph,application,Relation.DFG_ARGUMENT).isEmpty());
            assertTrue(targets(graph,application,Relation.DFG_RETURN).isEmpty());
            assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
            return;
        }
        final Node formal = assertInstanceOf(DataFlowOccurrence.class,target(graph,application,Relation.DFG_ARGUMENT));
        assertEquals(List.of(targetFunction.parameters().get(slot.position())),targets(graph,formal,Relation.FLOW_ORIGIN));
        assertEquals(List.of(call),targets(graph,formal,Relation.FLOW_CALL));
        final var returned = targets(graph,formal,Relation.DFG_RETURN);
        assertEquals(1,returned.size());
        final Node result = assertInstanceOf(DataFlowOccurrence.class,returned.getFirst());
        assertTrue(targets(graph,application,Relation.DFG_RETURN).contains(result));
        assertEquals(List.of(call),targets(graph,result,Relation.FLOW_CALL));
        assertInstanceOf(Return.class,target(graph,result,Relation.FLOW_ORIGIN));
        assertEquals(List.of(call),targets(graph,result,Relation.DFG_RETURN));
        assertEquals(Set.of(result),graph.incoming(call,Relation.DFG_RETURN));
    }

    private static EffectiveArguments.Defaulted defaultSlot(final Graph graph, final NamedCall call, final int position) {
        return assertInstanceOf(EffectiveArguments.Defaulted.class,graph.effectiveArguments(call).orElseThrow().slots().get(position));
    }

    private static List<NamedCall> calls(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(c -> c.name().equals(name)).sorted(Comparator.comparingInt(c -> c.fragment().orElseThrow().begin().offset())).toList();
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,CppFunctionTypeTest.roundTrip(graph));
    }
}
