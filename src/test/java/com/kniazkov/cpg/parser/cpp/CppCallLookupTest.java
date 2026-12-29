/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppCallLookupTest {
    @Test
    void originalIssueHasThreeVisibleWrittenOccurrencesBeforeSelection() throws Exception {
        final var source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/call-lookup.cpp"));
        assertEquals("int f(int); int f(double); int f(int); int g() { return f(1); }\n",source);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALL_LOOKUP).build(),
                ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALLS,AnalysisResult.HAS_TYPE).build(),
                ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(new StringSource("call-lookup.cpp",source));
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                    final var call = calls(graph).getFirst();
                    final var candidates = unit.functions().subList(0,3);
                    assertEquals("f(1)",text(source,call));
                    assertEquals(1,call.arguments().size());
                    assertEquals(List.of("int f(int);","int f(double);","int f(int);"),
                        candidates.stream().map(fn -> text(source,fn)).toList());
                    assertNotSame(candidates.getFirst(),candidates.getLast());
                    assertTrue(candidates.getFirst().fragment().orElseThrow().end().offset()
                        < candidates.getLast().fragment().orElseThrow().begin().offset());
                    final var lookup = lookup(graph,call,CallLookupResult.Status.FOUND);
                    assertEquals(candidates,lookup.candidates());
                    assertSame(graph.scope(unit).orElseThrow(),lookup.scope().orElseThrow());
                    assertEquals(List.of(lookup.scope().orElseThrow()),targets(graph,call,Relation.CALL_LOOKUP_SCOPE));
                    assertTrue(targets(graph,call,Relation.CALL_CANDIDATE).containsAll(candidates));
                    assertEquals(3,targets(graph,call,Relation.CALL_CANDIDATE).size());
                    assertTrue(targets(graph,call,Relation.REFERS_TO).isEmpty());
                    if (!config.analysisResults(java.util.EnumSet.allOf(AnalysisResult.class)).contains(AnalysisResult.CALLS)) {
                        assertTrue(graph.functionType(candidates.getFirst()).isEmpty());
                        assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                        assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                    } else {
                        // Ordinary lookup retains all three occurrences even
                        // though exact selection now proves one entity target.
                        assertEquals(List.of(candidates.getFirst()),targets(graph,call,Relation.CALLS));
                        assertSame(type(graph,candidates.getFirst()),type(graph,call));
                    }
                }
            }
        }
    }

    @Test
    void lateFunctionsHiddenLocalNamesUnknownTypesAndMissingNamesHaveIndependentLookup() throws Exception {
        final String source = "int f(int); int early(){return f(1);} int f(double); int late(){return f(1.0);} "
            + "int shadow(){int f;return f(1);} int unknown(){return f(missing(1));} "
            + "int noCandidate(){return never(2);} int before(){return later(1);} int later(int);";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                final var global = graph.scope(unit).orElseThrow();
                final var f = unit.functions().stream().filter(fn -> fn.name().equals("f")).toList();
                final var early = returnedCall(graph,"early");
                assertEquals(List.of(f.getFirst()),lookup(graph,early,CallLookupResult.Status.FOUND).candidates());
                assertEquals(List.of(f.getFirst()),targets(graph,early,Relation.CALLS));
                final var late = returnedCall(graph,"late");
                assertEquals(f,lookup(graph,late,CallLookupResult.Status.FOUND).candidates());
                assertEquals(List.of(f.getLast()),targets(graph,late,Relation.CALLS));
                final var shadow = returnedCall(graph,"shadow");
                final var hidden = lookup(graph,shadow,CallLookupResult.Status.HIDDEN);
                assertTrue(hidden.candidates().isEmpty());
                assertNotSame(global,hidden.scope().orElseThrow());
                assertEquals(graph.scope(shadow),hidden.scope());
                assertTrue(targets(graph,shadow,Relation.CALLS).isEmpty());
                final var unknown = returnedCall(graph,"unknown");
                assertEquals(f,lookup(graph,unknown,CallLookupResult.Status.FOUND).candidates());
                assertTrue(targets(graph,unknown,Relation.CALLS).isEmpty());
                final var inner = assertInstanceOf(NamedCall.class,unknown.arguments().getFirst());
                for (final var absent : List.of(inner,returnedCall(graph,"noCandidate"),returnedCall(graph,"before"))) {
                    assertTrue(lookup(graph,absent,CallLookupResult.Status.NOT_FOUND).scope().isEmpty());
                    assertTrue(targets(graph,absent,Relation.CALLS).isEmpty());
                }
            }
        }
    }

    @Test
    void unresolvedDeclarationAlternativeDoesNotLeakOuterFunctions() throws Exception {
        final String source = "int f(int); int g(){ T * f; return f(1); }";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var call = returnedCall(graph,"g");
                final var proof = lookup(graph,call,CallLookupResult.Status.UNPROVEN);
                assertTrue(proof.candidates().isEmpty());
                assertTrue(proof.scope().isPresent());
                assertTrue(targets(graph,call,Relation.CALL_CANDIDATE).isEmpty());
                assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void selectedLookupDoesNotPublishTypesReferencesControlOrDataFlow() throws Exception {
        final String source = "int f(int x){return x;} int g(int y){return f(y);}";
        try (var selected = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALL_LOOKUP).build());
             var types = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build());
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var raw = selected.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var call = returnedCall(graph,"g");
                assertEquals(List.of(function(graph,"f")),lookup(graph,call,CallLookupResult.Status.FOUND).candidates());
                assertTrue(graph.nodes().stream().noneMatch(ComputedType.class::isInstance));
                assertTrue(graph.nodes().stream().flatMap(node -> graph.edges(node).stream()).noneMatch(edge ->
                    edge.relation() == Relation.HAS_TYPE || edge.relation() == Relation.REFERS_TO
                        || edge.relation() == Relation.CALLS || edge.relation() == Relation.HAS_ENTITY
                        || edge.relation().isDataFlow() || edge.relation().name().startsWith("CFG_")
                        || edge.relation() == Relation.HAS_ENTRY || edge.relation() == Relation.HAS_EXIT));
            }
            for (final var graph : List.of(types.parse(source),syntax.parse(source))) {
                final var call = returnedCall(graph,"g");
                assertFalse(graph.hasCallLookupFacts(call));
                assertTrue(graph.callLookup(call).isEmpty());
                assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void sizeofUsesLookupForUnevaluatedTypeWithoutExecutedCall() throws Exception {
        final String source = "int f(int); int g(){return sizeof(f(1));}";
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CONSTANTS).build(),
                ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build(),
                ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var call = calls(graph).getFirst();
                    final var size = graph.treeNodes().stream().filter(Sizeof.class::isInstance).findFirst().orElseThrow();
                    assertEquals(List.of(function(graph,"f")),lookup(graph,call,CallLookupResult.Status.FOUND).candidates());
                    assertEquals("f(1)",text(source,call));
                    assertEquals(ComputedType.Kind.INT,type(graph,call).kind());
                    assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                    assertEquals("sizeof(f(1))",text(source,size));
                    assertTrue(graph.incoming(call,Relation.CFG_EVALUATES).isEmpty());
                }
            }
        }
    }

    @Test
    void classCompleteLookupAndReceiverSelectionRemainSeparate() throws Exception {
        final String source = "class C{public:int invoke(int x){return later(x);} int later(int);}; "
            + "int main(){C c;return c.invoke(1);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var clazz = assertInstanceOf(CppClass.class,assertInstanceOf(TranslationUnit.class,graph.root()).declarations().getFirst());
                final var methods = clazz.members().stream().filter(Function.class::isInstance).map(Function.class::cast).toList();
                final var named = calls(graph).getFirst();
                final var lookup = lookup(graph,named,CallLookupResult.Status.FOUND);
                assertSame(graph.scope(clazz).orElseThrow(),lookup.scope().orElseThrow());
                assertEquals(List.of(methods.getLast()),lookup.candidates());
                assertEquals(List.of(methods.getLast()),targets(graph,named,Relation.CALLS));
                final var member = graph.treeNodes().stream().filter(MemberCall.class::isInstance).map(MemberCall.class::cast).findFirst().orElseThrow();
                assertTrue(targets(graph,member,Relation.CALL_CANDIDATE).isEmpty());
                assertEquals(List.of(methods.getFirst()),targets(graph,member,Relation.CALLS));
            }
        }
    }

    @Test
    void macroDeclarationOrderAndParallelProjectsAreDeterministic() throws Exception {
        final String source = "#define P(T) int f(T);\nP(int) P(double) P(int)\nint g(){return f(1);}";
        final var inputs = List.of(new StringSource("a.cpp",source),new StringSource("b.cpp",source));
        try (var serial = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALL_LOOKUP).maxWorkers(1).build());
             var parallel = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALL_LOOKUP).maxWorkers(3).build())) {
            final var plain = List.of(new StringSource("a.cpp","int f(int); int f(double); int f(int); int g(){return f(1);}"),
                new StringSource("b.cpp","int f(int); int f(double); int f(int); int g(){return f(1);}"));
            assertEquals(GraphSerializer.serialize(serial.parseProject(plain)),GraphSerializer.serialize(parallel.parseProject(plain)));
            final var raw = serial.parseProject(inputs);
            final var concurrentlyParsed = parallel.parseProject(inputs);
            // Historical macro provenance can enumerate detached tokens in
            // different orders even in syntax-only mode. Compare the exact
            // lookup projection independently of those unrelated vertices.
            final var expectedOrdinals = assertInstanceOf(Project.class,raw.root()).translationUnits().stream()
                .map(unit -> unit.functions().subList(0,3).stream()
                    .map(fn -> fn.property(Properties.TOKEN_ORDINAL).orElseThrow()).toList()).toList();
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw),concurrentlyParsed,
                    CppFunctionTypeTest.roundTrip(concurrentlyParsed))) {
                final var units = assertInstanceOf(Project.class,graph.root()).translationUnits();
                for (int index = 0; index < units.size(); index++) {
                    final var unit = units.get(index);
                    final var g = unit.functions().getLast();
                    final var call = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(g));
                    final var result = lookup(graph,call,CallLookupResult.Status.FOUND);
                    assertEquals(unit.functions().subList(0,3),result.candidates());
                    assertSame(graph.scope(unit).orElseThrow(),result.scope().orElseThrow());
                    final var ordinals = result.candidates().stream().map(fn -> fn.property(Properties.TOKEN_ORDINAL).orElseThrow()).toList();
                    assertEquals(ordinals.stream().sorted().distinct().toList(),ordinals);
                    assertEquals(expectedOrdinals.get(index),ordinals);
                    assertEquals(List.of("int","double","int"),result.candidates().stream()
                        .map(fn -> fn.parameters().getFirst().typeName()).toList());
                }
            }
        }
    }

    private static CallLookupResult lookup(final Graph graph, final NamedCall call, final CallLookupResult.Status expected) {
        final var result = graph.callLookup(call).orElseThrow();
        assertEquals(expected,result.status());
        assertEquals(expected.name(),graph.property(call,Properties.CALL_LOOKUP_STATUS).orElseThrow());
        assertEquals(result.candidates().size(),graph.property(call,Properties.CALL_CANDIDATE_COUNT).orElseThrow());
        return result;
    }

    private static List<NamedCall> calls(final Graph graph) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
    }

    private static NamedCall returnedCall(final Graph graph, final String name) {
        return assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,name)));
    }
}
