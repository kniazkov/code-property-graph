/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.CallLookupResult.Status;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppDefaultCallBindingTest {

    @Test
    void exactOriginalDeclarationPointRetainsEarlierPrototypeAndNoExecution() throws Exception {
        final var path = Path.of("specifications/cpp/03/tests/8.3.6-5/t_8_3_6_5_001.cpp");
        final String source = Files.readString(path);
        for (final var selected : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.CALL_LOOKUP),
            List.of(AnalysisResult.HAS_TYPE),List.of(AnalysisResult.CALLS),List.of(AnalysisResult.REFERS_TO),
            List.of(AnalysisResult.DEFAULT_ARGUMENTS),List.of(AnalysisResult.DIAGNOSTICS))) {
            final var builder = ParserConfiguration.builder(Language.CPP03)
                .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert","void assert(bool);\n")))
                .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of()));
            if (!selected.isEmpty()) builder.analysis(selected.toArray(AnalysisResult[]::new));
            try (var parser = new Parser(builder.build())) {
                final var raw = parser.parse(new StringSource(path.toString(),source));
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var candidates = ((TranslationUnit)graph.root()).functions().stream().filter(f -> f.name().equals("f")).toList();
                    assertEquals(2,candidates.size());
                    final var prototype = candidates.getFirst();
                    final var definition = candidates.getLast();
                    assertTrue(prototype.bodyOptional().isEmpty());
                    assertTrue(definition.bodyOptional().isPresent());
                    final var parameter = function(graph,"g").parameters().getFirst();
                    final var call = assertInstanceOf(NamedCall.class,parameter.defaultArgument().orElseThrow());
                    assertSame(parameter,graph.parent(call).orElseThrow());
                    assertEquals("f(a)",text(source,call));
                    assertEquals(source.indexOf("f(a)"),call.fragment().orElseThrow().begin().offset());
                    assertEquals(path.toString(),call.fragment().orElseThrow().source().name());
                    final boolean typed = selected.isEmpty() || selected.contains(AnalysisResult.HAS_TYPE)
                        || selected.contains(AnalysisResult.CALLS);
                    if (typed || selected.contains(AnalysisResult.CALL_LOOKUP)) {
                        assertEquals(Status.FOUND,graph.callLookup(call).orElseThrow().status());
                        assertEquals(List.of(prototype),graph.callLookup(call).orElseThrow().candidates());
                        assertSame(graph.scope(graph.root()).orElseThrow(),graph.callLookup(call).orElseThrow().scope().orElseThrow());
                    } else assertFalse(graph.hasCallLookupFacts(call));
                    if (typed) {
                        assertEquals(List.of(prototype),targets(graph,call,Relation.DEFAULT_CALL_TARGET));
                        assertSame(type(graph,prototype),type(graph,call));
                        final var arg = assertInstanceOf(Variable.class,call.arguments().getFirst());
                        assertInstanceOf(Declarator.class,target(graph,arg,Relation.REFERS_TO));
                    } else {
                        assertTrue(targets(graph,call,Relation.DEFAULT_CALL_TARGET).isEmpty());
                        assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                    }
                    final var omitted = graph.treeNodes().stream().filter(NamedCall.class::isInstance)
                        .map(NamedCall.class::cast).filter(c -> c.name().equals("g")).findFirst().orElseThrow();
                    assertTrue(omitted.arguments().isEmpty());
                    assertTrue(targets(graph,omitted,Relation.DEFAULT_CALL_TARGET).isEmpty());
                    noExecution(graph,call);
                    // The already-written g() remains an ordinary CFG occurrence.
                    // The detached application does not execute the stored f(a).
                    if (selected.isEmpty() || selected.contains(AnalysisResult.CALLS)) {
                        final var g = function(graph,"g");
                        assertEquals(List.of(g),targets(graph,omitted,Relation.CALLS));
                        assertSame(type(graph,g),type(graph,omitted));
                        final var plan = graph.effectiveArguments(omitted).orElseThrow();
                        assertEquals(EffectiveArguments.Status.COMPLETE,plan.status());
                        final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,plan.slots().getFirst());
                        assertSame(parameter,slot.parameter());
                        assertSame(call,slot.source());
                        assertTrue(graph.parent(slot.application()).isEmpty());
                    } else {
                        assertTrue(targets(graph,omitted,Relation.HAS_TYPE).isEmpty());
                        assertTrue(targets(graph,omitted,Relation.CALLS).isEmpty());
                        assertFalse(graph.hasEffectiveArgumentFacts(omitted));
                    }
                    assertTrue(targets(graph,omitted,Relation.REFERS_TO).isEmpty());
                    assertTrue(graph.incoming(omitted,Relation.CFG_EVALUATES).isEmpty());
                    final var evaluations = graph.incoming(omitted,Relation.CFG_DEFAULT_CALL);
                    assertEquals(selected.isEmpty() ? 1 : 0,evaluations.size());
                    if (selected.isEmpty()) {
                        final Node occurrence = assertInstanceOf(DefaultEvaluation.class,evaluations.iterator().next());
                        assertEquals(List.of(call),targets(graph,occurrence,Relation.CFG_DEFAULT_ORIGIN));
                        assertEquals(List.of(prototype),targets(graph,occurrence,Relation.CFG_DEFAULT_CALL_TARGET));
                        assertEquals(List.of(omitted),targets(graph,occurrence,Relation.CFG_NEXT));
                        assertEquals(1,graph.incoming(occurrence,Relation.CFG_EVALUATES).size());
                    }
                    if (selected.isEmpty()) {
                        final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,
                            graph.effectiveArguments(omitted).orElseThrow().slots().getFirst());
                        CppEffectiveDefaultDataFlowTest.assertOpaqueFlow(graph,omitted,slot,function(graph,"g"),true);
                    } else assertTrue(graph.incoming(omitted,Relation.DFG_RETURN).isEmpty());
                    assertTrue(graph.edges(omitted).stream().noneMatch(e -> e.relation().isDataFlow()));
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void onlyWrittenDefaultCallsRequestLookupForTypeAnalysis() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config)) {
            final var old = parser.parse("int f(int); int run(){return f(1);}");
            final var oldCall = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(old,"run")));
            assertFalse(old.hasCallLookupFacts(oldCall));
            assertTrue(targets(old,oldCall,Relation.HAS_TYPE).isEmpty());
            final var graph = parser.parse("int f(int); int g(int a=f(1)); int run(){return f(1);}");
            final var ordinary = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"run")));
            final var written = written(graph,"g");
            assertEquals(List.of(function(graph,"f")),graph.callLookup(written).orElseThrow().candidates());
            assertEquals(List.of(function(graph,"f")),targets(graph,written,Relation.DEFAULT_CALL_TARGET));
            assertTrue(graph.hasCallLookupFacts(ordinary));
            assertTrue(targets(graph,ordinary,Relation.DEFAULT_CALL_TARGET).isEmpty());
            assertTrue(targets(graph,ordinary,Relation.HAS_TYPE).isEmpty());
            noExecution(graph,ordinary);
            noExecution(graph,written);
        }
    }

    @Test
    void nestedCallsAndLocalPrototypesRetainTheirActualVisibleTargets() throws Exception {
        final String source = "int f(int); int next(); int g(int a=f(next())); "
            + "void body(){int local(int); int inner(int a=local(1));} "
            + "int run(){return f(3);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var outer = written(graph,"g");
                final var inner = assertInstanceOf(NamedCall.class,outer.arguments().getFirst());
                for (final var pair : List.of(List.of(outer,function(graph,"f")),List.of(inner,function(graph,"next")),
                    List.of(written(graph,"inner"),function(graph,"local")))) {
                    final var use = assertInstanceOf(NamedCall.class,pair.getFirst());
                    final var declaration = pair.getLast();
                    assertEquals(List.of(declaration),graph.callLookup(use).orElseThrow().candidates());
                    assertEquals(List.of(declaration),targets(graph,use,Relation.DEFAULT_CALL_TARGET));
                    assertEquals(ComputedType.Kind.INT,type(graph,use).kind());
                    noExecution(graph,use);
                }
                final var ordinary = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"run")));
                assertEquals(List.of(function(graph,"f")),targets(graph,ordinary,Relation.CALLS));
                assertTrue(targets(graph,ordinary,Relation.DEFAULT_CALL_TARGET).isEmpty());
            }
        }
    }

    @Test
    void unknownHiddenAmbiguousInvalidAndUnprovedConversionNeverSelect() throws Exception {
        final String source = "int f(int); int overlap(int); int overlap(int,int=1); "
            + "int one(int a=f()); int two(int a=f(1.5)); int three(int a=missing(1)); "
            + "int four(int a=overlap(1)); int lateUse(int a=late(1)); int late(int); "
            + "int hidden(int f, int a=f(1)); int invalid(int x, int a=f(x)); "
            + "int (*pointer)(int a=f(1)); int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final var name : List.of("one","two","three","four","lateUse","hidden","invalid")) {
                    final var call = written(graph,name);
                    final var status = switch(name) {
                        case "three","lateUse" -> Status.NOT_FOUND;
                        case "hidden" -> Status.HIDDEN;
                        default -> Status.FOUND;
                    };
                    assertEquals(status,graph.callLookup(call).orElseThrow().status(),name);
                    assertTrue(targets(graph,call,Relation.DEFAULT_CALL_TARGET).isEmpty(),name);
                    assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty(),name);
                    noExecution(graph,call);
                }
                final var rejected = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(c -> c.fragment().orElseThrow().begin().offset() > source.indexOf("(*pointer)")).findFirst().orElseThrow();
                assertFalse(graph.hasCallLookupFacts(rejected));
                assertTrue(targets(graph,rejected,Relation.DEFAULT_CALL_TARGET).isEmpty());
                assertNotNull(function(graph,"tail"));
            }
        }
    }

    private static Function function(final Graph graph, final String name) {
        final var found = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name)).toList();
        assertEquals(1,found.size(),name); return found.getFirst();
    }

    private static NamedCall written(final Graph graph, final String name) {
        return assertInstanceOf(NamedCall.class,function(graph,name).parameters().getLast().defaultArgument().orElseThrow());
    }

    private static void noExecution(final Graph graph, final NamedCall call) {
        assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
        assertTrue(targets(graph,call,Relation.REFERS_TO).isEmpty());
        assertTrue(graph.incoming(call,Relation.CFG_EVALUATES).isEmpty());
        assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
        assertTrue(graph.edges(call).stream().noneMatch(e -> e.relation().isDataFlow()));
    }
}
