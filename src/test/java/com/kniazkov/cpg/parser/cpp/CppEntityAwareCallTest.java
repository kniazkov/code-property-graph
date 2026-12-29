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
import com.kniazkov.cpg.analysis.dataflow.DirectCallFlow;
import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppEntityAwareCallTest {
    @Test
    void exactIssueHasThreeVisibleOccurrencesTwoEntitiesAndOneCallTarget() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/call-lookup.cpp"));
        assertEquals("int f(int); int f(double); int f(int); int g() { return f(1); }\n",source);
        try (var parser = new Parser(Language.CPP03);
             var selected = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALLS).build())) {
            for (final var raw : List.of(parser.parse(source),selected.parse(source))) {
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var f = functions(graph,"f");
                    final var call = call(graph,"g");
                    assertEquals("f(1)",text(source,call));
                    assertEquals(List.of("int f(int);","int f(double);","int f(int);"),
                        f.stream().map(fn -> text(source,fn)).toList());
                    assertEquals(f,graph.callLookup(call).orElseThrow().candidates());
                    final var integer = graph.declarationEntity(f.getFirst()).orElseThrow();
                    final var real = graph.declarationEntity(f.get(1)).orElseThrow();
                    assertSame(integer,graph.declarationEntity(f.getLast()).orElseThrow());
                    assertNotSame(integer,real);
                    assertEquals(List.of(f.getFirst(),f.getLast()),graph.entityOccurrences(integer));
                    assertEquals(List.of(f.get(1)),graph.entityOccurrences(real));
                    assertSame(graph.functionType(f.getFirst()).orElseThrow(),graph.functionType(f.getLast()).orElseThrow());
                    assertNotSame(graph.functionType(f.getFirst()).orElseThrow(),graph.functionType(f.get(1)).orElseThrow());
                    assertEquals(List.of(f.getFirst()),targets(graph,call,Relation.CALLS));
                    assertSame(type(graph,f.getFirst()),type(graph,call));
                    assertTrue(targets(graph,call,Relation.REFERS_TO).isEmpty());
                    assertTrue(graph.entityDefinition(integer).isEmpty());
                    assertNoCallFlow(graph,function(graph,"g"),call);
                }
            }
        }
    }

    @Test
    void definitionMustBeVisibleAndOnlyActualBodyCanSupplyDataFlow() throws Exception {
        final String source = "int f(int); int f(int x); int early(){return f(1);} "
            + "int f(int y){return y;} int late(){return f(2);} int f(double); int f(int,int); "
            + "int real(){return f(1.0);} int pair(){return f(1,2);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var f = functions(graph,"f");
                final var definition = f.get(2);
                final var early = call(graph,"early");
                final var late = call(graph,"late");
                assertEquals(f.subList(0,2),graph.callLookup(early).orElseThrow().candidates());
                assertEquals(f.subList(0,3),graph.callLookup(late).orElseThrow().candidates());
                assertSame(definition,graph.entityDefinition(graph.declarationEntity(f.getFirst()).orElseThrow()).orElseThrow());
                assertEquals(DeclarationKind.DECLARATION_ONLY,graph.declarationKind(f.getFirst()).orElseThrow());
                assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(definition).orElseThrow());
                assertEquals(List.of(f.getFirst()),targets(graph,early,Relation.CALLS));
                assertSame(type(graph,f.getFirst()),type(graph,early));
                assertNoCallFlow(graph,function(graph,"early"),early);
                assertEquals(List.of(definition),targets(graph,late,Relation.CALLS));
                assertSame(type(graph,definition),type(graph,late));
                final var detail = DirectCallFlow.forCall(graph,function(graph,"late"),late).orElseThrow();
                assertSame(definition,detail.target());
                assertFalse(targets(graph,late.arguments().getFirst(),Relation.DFG_ARGUMENT).isEmpty());
                assertFalse(graph.incoming(late,Relation.DFG_RETURN).isEmpty());
                assertEquals(List.of(f.get(3)),targets(graph,call(graph,"real"),Relation.CALLS));
                assertEquals(List.of(f.get(4)),targets(graph,call(graph,"pair"),Relation.CALLS));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void conflictUnknownDamagedAndMultipleVisibleDefinitionsNeverSelectArbitraryBody() throws Exception {
        final String source = "int conflict(int); double conflict(int); int conflict(double); "
            + "int unsure(int); int unsure(Missing); int broken(int); int broken(int x){return 1+;} "
            + "int twins(int x){return x;} int before(){return twins(1);} int twins(int y){return y;} "
            + "int after(){return twins(1);} int twinReal(double); "
            + "int a(){return conflict(1);} int b(){return conflict(1.0);} int c(){return unsure(1);} "
            + "int d(){return broken(1);} int f(int); int f(int); int e(){return f(missing);} "
            + "int okay(){return f(1);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final String name : List.of("a","c","d","after","e")) {
                    final var call = call(graph,name);
                    assertEquals(CallLookupResult.Status.FOUND,graph.callLookup(call).orElseThrow().status(),name);
                    assertTrue(targets(graph,call,Relation.CALLS).isEmpty(),name);
                    assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty(),name);
                    assertNoCallFlow(graph,function(graph,name),call);
                }
                assertEquals(List.of(functions(graph,"conflict").getLast()),targets(graph,call(graph,"b"),Relation.CALLS));
                final var twins = functions(graph,"twins");
                final var entity = graph.declarationEntity(twins.getFirst()).orElseThrow();
                assertSame(entity,graph.declarationEntity(twins.getLast()).orElseThrow());
                assertTrue(graph.entityDefinition(entity).isEmpty());
                // The later ill-formed redefinition does not enter earlier
                // lookup. This is a visible target fact, not whole-program ODR validity.
                final var before = call(graph,"before");
                assertEquals(List.of(twins.getFirst()),graph.callLookup(before).orElseThrow().candidates());
                assertEquals(List.of(twins.getFirst()),targets(graph,before,Relation.CALLS));
                assertSame(twins.getFirst(),DirectCallFlow.forCall(graph,function(graph,"before"),before).orElseThrow().target());
                assertEquals(List.of(functions(graph,"f").getFirst()),targets(graph,call(graph,"okay"),Relation.CALLS));
                assertTrue(DiagnosticCollector.collect(graph).stream().anyMatch(item ->
                    item.code().equals("type.conflictingFunctionResult") && text(source,item).equals("double conflict(int);")));
            }
        }
    }

    @Test
    void localHidingAndUnsupportedBlockRepeatsNeverMergeWithGlobalEntities() throws Exception {
        final String source = "int f(int); int f(int); int outer(){return f(1);} "
            + "int hidden(){int f;return f(1);} int local(){int f(int);int f(int);return f(1);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var f = functions(graph,"f");
                assertEquals(List.of(f.getFirst()),targets(graph,call(graph,"outer"),Relation.CALLS));
                final var hidden = call(graph,"hidden");
                assertEquals(CallLookupResult.Status.HIDDEN,graph.callLookup(hidden).orElseThrow().status());
                assertTrue(targets(graph,hidden,Relation.CALLS).isEmpty());
                final var local = call(graph,"local");
                final var localCandidates = graph.callLookup(local).orElseThrow().candidates();
                assertEquals(2,localCandidates.size());
                assertTrue(localCandidates.stream().noneMatch(f::contains));
                assertTrue(localCandidates.stream().allMatch(fn -> graph.declarationEntity(fn).isEmpty()));
                assertTrue(targets(graph,local,Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void sizeofMayUseExactEntityTypeWithoutPublishingExecution() throws Exception {
        final String source = "int f(int); int f(int); int use(){return sizeof(f(1));} int f(int x){return x;}";
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CONSTANTS).build(),
                ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build(),
                ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var f = functions(graph,"f");
                    final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).findFirst().orElseThrow();
                    assertEquals(f.subList(0,2),graph.callLookup(call).orElseThrow().candidates());
                    assertTrue(graph.declarationEntity(f.getFirst()).isPresent());
                    assertSame(type(graph,f.getFirst()),type(graph,call));
                    assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                    assertNoCallFlow(graph,function(graph,"use"),call);
                }
            }
        }
    }

    @Test
    void equalSignaturesAcrossTranslationUnitsStillUseOnlyTheirOwnVisibleOccurrences() throws Exception {
        final var inputs = List.of(new StringSource("a.cpp","int f(int);int f(int);int g(){return f(1);}"),
            new StringSource("b.cpp","int f(int x){return x;}int g(){return f(1);}"));
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parseProject(inputs);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var project = assertInstanceOf(Project.class,graph.root());
                final var a = project.translationUnits().getFirst();
                final var b = project.translationUnits().getLast();
                final var first = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(a.functions().getLast()));
                final var second = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(b.functions().getLast()));
                assertEquals(a.functions().subList(0,2),graph.callLookup(first).orElseThrow().candidates());
                assertEquals(List.of(a.functions().getFirst()),targets(graph,first,Relation.CALLS));
                assertNoCallFlow(graph,a.functions().getLast(),first);
                assertEquals(List.of(b.functions().getFirst()),targets(graph,second,Relation.CALLS));
                assertNotSame(graph.declarationEntity(a.functions().getFirst()).orElseThrow(),
                    graph.declarationEntity(b.functions().getFirst()).orElseThrow());
            }
        }
    }

    private static void assertNoCallFlow(final Graph graph, final Function caller, final NamedCall call) {
        assertTrue(DirectCallFlow.forCall(graph,caller,call).isEmpty());
        assertTrue(call.arguments().stream().allMatch(arg -> targets(graph,arg,Relation.DFG_ARGUMENT).isEmpty()));
        assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
    }

    private static List<Function> functions(final Graph graph, final String name) {
        return assertInstanceOf(TranslationUnit.class,graph.root()).functions().stream()
            .filter(fn -> fn.name().equals(name)).toList();
    }

    private static NamedCall call(final Graph graph, final String name) {
        return assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,name)));
    }
}
