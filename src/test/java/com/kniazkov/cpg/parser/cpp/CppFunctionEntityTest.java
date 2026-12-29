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
import com.kniazkov.cpg.analysis.DeclarationEntityPass;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.GraphPassGroup;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class CppFunctionEntityTest {

    @Test
    void exactIssueThreeOccurrencesOneEntityOneDefinitionAndNoMergedAst() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/function-entities.cpp"));
        assertEquals("int f(int); int f(int x); int f(int y) { return y; }\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                final var f = occurrences(graph,"f");
                assertEquals(3,f.size());
                assertEquals(List.of("int f(int);","int f(int x);","int f(int y) { return y; }"),
                    f.stream().map(fn -> text(source,fn)).toList());
                assertEquals(List.of(DeclarationKind.DECLARATION_ONLY,DeclarationKind.DECLARATION_ONLY,DeclarationKind.DEFINITION),
                    f.stream().map(fn -> graph.declarationKind(fn).orElseThrow()).toList());
                assertTrue(f.get(0).parameters().getFirst().name().isEmpty());
                assertEquals("x",f.get(1).parameters().getFirst().name().orElseThrow());
                assertEquals("y",f.get(2).parameters().getFirst().name().orElseThrow());
                assertTrue(f.get(0).bodyOptional().isEmpty() && f.get(1).bodyOptional().isEmpty());
                assertTrue(f.get(2).bodyOptional().isPresent());
                final var entity = assertOneEntity(graph,f);
                assertEquals("f",entity.name());
                assertEquals(DeclarationEntity.Kind.FUNCTION,entity.kind());
                assertTrue(graph.parent(entity).isEmpty() && entity.fragment().isEmpty());
                assertTrue(entity.type().children().isEmpty());
                assertEquals(List.of(unit,unit,unit),f.stream().map(fn -> graph.parent(fn).orElseThrow()).toList());
                final var scope = graph.scope(unit).orElseThrow();
                assertSame(scope,graph.entityScope(entity).orElseThrow());
                for (final var fn : f) {
                    assertEquals(List.of(scope),List.copyOf(graph.incoming(fn,Relation.DECLARES)));
                    assertNotSame(scope,graph.scope(fn).orElseThrow());
                }
                final var callable = graph.functionType(f.getFirst()).orElseThrow();
                assertSame(callable,graph.entityType(entity).orElseThrow());
                assertEquals(List.of(type(graph,f.getFirst())),graph.functionSignature(callable).orElseThrow().parameters());
                assertSame(f.getLast(),graph.entityDefinition(entity).orElseThrow());
                assertEquals(List.of(f.getLast()),targets(graph,entity,Relation.ENTITY_DEFINITION));
                final var returned = CppFunctionTypeTest.returned(f.getLast());
                assertEquals(List.of(f.getLast().parameters().getFirst()),targets(graph,returned,Relation.REFERS_TO));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void normalizedArraysFunctionsCvAndAliasShareEntityButDistinctOverloadsDoNot() throws Exception {
        final String source = "int arr(int a[3]); int arr(int *p){return 0;} "
            + "int callback(int cb(int)); int callback(int (*ptr)(int)){return 0;} "
            + "typedef int F(int); F f; int f(int x){return x;} "
            + "int cv(const int x); int cv(int y){return y;} "
            + "int over(int); int over(double); int over(int,int); "
            + "int neighbor(int); void body(){ int neighbor(int); } class K{public:int neighbor(int);};";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final String name : List.of("arr","callback","f","cv")) {
                    final var pair = occurrences(graph,name);
                    final var entity = assertOneEntity(graph,pair);
                    assertSame(pair.getLast(),graph.entityDefinition(entity).orElseThrow(),name);
                    assertSame(graph.functionType(pair.getFirst()).orElseThrow(),graph.functionType(pair.getLast()).orElseThrow());
                }
                final var array = occurrences(graph,"arr").getFirst().parameters().getFirst();
                assertEquals(ComputedType.Kind.ARRAY,graph.parameterWrittenType(array).orElseThrow().kind());
                assertEquals(ComputedType.Kind.POINTER,type(graph,array).kind());
                final var cb = occurrences(graph,"callback").getFirst().parameters().getFirst();
                assertEquals(ComputedType.Kind.FUNCTION,graph.parameterWrittenType(cb).orElseThrow().kind());
                assertEquals(ComputedType.Kind.POINTER,type(graph,cb).kind());
                assertTrue(occurrences(graph,"f").getFirst().aliasDeclarator().isPresent());
                assertTrue(occurrences(graph,"f").getFirst().parameters().isEmpty());
                final var overloads = occurrences(graph,"over");
                assertEquals(3,overloads.size());
                assertEquals(3,overloads.stream().map(fn -> graph.declarationEntity(fn).orElseThrow()).distinct().count());
                for (final var fn : overloads) {
                    final var entity = graph.declarationEntity(fn).orElseThrow();
                    assertEquals(List.of(fn),graph.entityOccurrences(entity));
                    assertTrue(graph.entityDefinition(entity).isEmpty());
                }
                final var global = occurrences(graph,"neighbor").getFirst();
                final var entity = graph.declarationEntity(global).orElseThrow();
                final var neighbors = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                    .filter(fn -> fn.name().equals("neighbor")).toList();
                assertEquals(3,neighbors.size());
                assertEquals(List.of(global),graph.entityOccurrences(entity));
                assertTrue(neighbors.stream().filter(fn -> fn != global).allMatch(fn -> graph.declarationEntity(fn).isEmpty()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void returnOnlyConflictIsPreciseAndNeverCreatesFalseEntityEvenWithDiagnosticsOff() throws Exception {
        final String source = "int bad(int); double bad(int); int bad(double); int tail(); "
            + "int use(){bad(1);return bad(1.0);}";
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var bad = occurrences(graph,"bad");
                    assertEquals(3,bad.size());
                    assertTrue(graph.declarationEntity(bad.get(0)).isEmpty());
                    assertTrue(graph.declarationEntity(bad.get(1)).isEmpty());
                    assertEquals(CppFunctionTypeTest.signature(graph,bad.get(0)).parameters(),CppFunctionTypeTest.signature(graph,bad.get(1)).parameters());
                    assertNotSame(type(graph,bad.get(0)),type(graph,bad.get(1)));
                    final var other = graph.declarationEntity(bad.get(2)).orElseThrow();
                    assertEquals(List.of(bad.get(2)),graph.entityOccurrences(other));
                    assertTrue(graph.entityDefinition(other).isEmpty());
                    assertTrue(graph.declarationEntity(function(graph,"tail")).isPresent());
                    final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                        .filter(c -> c.name().equals("bad")).toList();
                    for (final var call : calls) {
                        // The existing resolver behavior does not change.
                        assertEquals(text(source,call).equals("bad(1)") ? List.of() : List.of(bad.get(2)),targets(graph,call,Relation.CALLS));
                    }
                    if (level == DiagnosticLevel.OFF) {
                        assertTrue(DiagnosticCollector.collect(graph,level).isEmpty());
                    } else {
                        final var errors = DiagnosticCollector.collect(graph);
                        assertEquals(List.of("type.conflictingFunctionResult"),errors.stream().map(Diagnostic::code).toList());
                        assertEquals(List.of("bad"),errors.getFirst().parameters());
                        assertEquals("double bad(int);",text(source,errors.getFirst()));
                    }
                }
            }
        }
    }

    @Test
    void unknownDamagedVariadicAndStorageBucketsDoNotClaimUniqueness() throws Exception {
        final String source = "int unsure(int); int unsure(Missing); int broken(int); int broken(int x){return 1+;} "
            + "int variadic(int,...); int variadic(int); static int internal(int); int internal(int); "
            + "int twins(int x){return x;} int twins(int y){return y;} int next(int); int next(int x){return x;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final String name : List.of("unsure","broken","variadic","internal")) {
                    final var items = occurrences(graph,name);
                    assertEquals(2,items.size(),name);
                    assertTrue(items.stream().allMatch(fn -> graph.declarationEntity(fn).isEmpty()),name);
                }
                final var twins = occurrences(graph,"twins");
                final var entity = assertOneEntity(graph,twins);
                assertEquals(2,twins.stream().filter(fn -> graph.declarationKind(fn).orElseThrow()==DeclarationKind.DEFINITION).count());
                assertTrue(graph.entityDefinition(entity).isEmpty());
                assertTrue(targets(graph,entity,Relation.ENTITY_DEFINITION).isEmpty());
                final var next = occurrences(graph,"next");
                assertSame(next.getLast(),graph.entityDefinition(assertOneEntity(graph,next)).orElseThrow());
            }
        }
    }

    @Test
    void entityOnlyProductStaysIndependentAndExactCallsConsumeEntities() throws Exception {
        final String source = "int f(int); int f(int x); int f(int y){return y;} int run(){return f(1);}";
        try (var indexed = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATION_ENTITIES).build());
             var selected = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALLS,AnalysisResult.HAS_TYPE).build());
             var full = new Parser(Language.CPP03);
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var entityGraph = indexed.parse(source);
            final var entity = assertOneEntity(entityGraph,occurrences(entityGraph,"f"));
            assertTrue(entityGraph.entityDefinition(entity).isPresent());
            assertTrue(entityGraph.nodes().stream().allMatch(n -> targets(entityGraph,n,Relation.CALLS).isEmpty()
                && targets(entityGraph,n,Relation.REFERS_TO).isEmpty()));
            final var selectedGraph = selected.parse(source);
            final var selectedOccurrences = occurrences(selectedGraph,"f");
            assertSame(selectedOccurrences.getLast(),selectedGraph.entityDefinition(
                assertOneEntity(selectedGraph,selectedOccurrences)).orElseThrow());
            final var fullGraph = full.parse(source);
            final var fullEntity = assertOneEntity(fullGraph,occurrences(fullGraph,"f"));
            assertTrue(fullGraph.entityDefinition(fullEntity).isPresent());
            for (final var graph : List.of(entityGraph,selectedGraph,fullGraph)) {
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).findFirst().orElseThrow();
                assertEquals("f(1)",text(source,call));
                if (graph == entityGraph) {
                    assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                    assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                    assertTrue(graph.callLookup(call).isEmpty());
                } else {
                    final var declarations = occurrences(graph,"f");
                    assertEquals(declarations,graph.callLookup(call).orElseThrow().candidates());
                    assertEquals(List.of(declarations.getLast()),targets(graph,call,Relation.CALLS));
                    assertSame(type(graph,declarations.getLast()),type(graph,call));
                }
            }
            final var syntaxOnly = syntax.parse(source);
            assertTrue(syntaxOnly.nodes().stream().noneMatch(DeclarationEntity.class::isInstance));
            assertTrue(syntaxOnly.nodes().stream().allMatch(n -> targets(syntaxOnly,n,Relation.HAS_ENTITY).isEmpty()));
        }
    }

    @Test
    void sameNamesInDifferentUnitsNeverShareEntityAndWorkerOrderingIsStable() throws Exception {
        final String source = "int f(int); int f(int x){return x;}";
        final var inputs = List.of(new StringSource("first.cpp",source),new StringSource("second.cpp",source));
        try (var serial = new Parser(ParserConfiguration.builder(Language.CPP03).maxWorkers(1).build());
             var parallel = new Parser(ParserConfiguration.builder(Language.CPP03).maxWorkers(3).build())) {
            final var raw = serial.parseProject(inputs);
            assertEquals(GraphSerializer.serialize(raw),GraphSerializer.serialize(parallel.parseProject(inputs)));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var units = assertInstanceOf(Project.class,graph.root()).translationUnits();
                final var a = assertOneEntity(graph,units.getFirst().functions());
                final var b = assertOneEntity(graph,units.getLast().functions());
                assertNotSame(a,b);
                assertNotSame(graph.entityScope(a).orElseThrow(),graph.entityScope(b).orElseThrow());
                assertSame(graph.entityType(a).orElseThrow(),graph.entityType(b).orElseThrow());
                assertSame(units.getFirst().functions().getLast(),graph.entityDefinition(a).orElseThrow());
                assertSame(units.getLast().functions().getLast(),graph.entityDefinition(b).orElseThrow());
            }
        }
    }

    @Test
    void malformedMembershipOrDefinitionEdgesNeverProjectFalseIdentityAndPassDoesNotDuplicate() throws Exception {
        try (var parser = new Parser(Language.CPP03);
             var workers = Executors.newFixedThreadPool(1)) {
            final var raw = parser.parse("int f(int); int f(int x){return x;}");
            final var members = occurrences(raw,"f");
            final var entity = assertOneEntity(raw,members);
            final var reindexed = GraphPassGroup.run(raw,List.of(new DeclarationEntityPass(true)),workers);
            assertSame(entity,assertOneEntity(reindexed,members));
            final var badDefinition = raw.edit().addEdge(entity,members.getFirst(),Relation.ENTITY_DEFINITION).create();
            assertTrue(badDefinition.entityDefinition(entity).isEmpty());
            final var second = new DeclarationEntity("f",DeclarationEntity.Kind.FUNCTION);
            final var badMembership = raw.edit().addEdge(members.getFirst(),second,Relation.HAS_ENTITY).create();
            assertTrue(badMembership.declarationEntity(members.getFirst()).isEmpty());
            assertTrue(badMembership.entityOccurrences(entity).isEmpty());
            assertTrue(badMembership.entityDefinition(entity).isEmpty());
        }
    }

    private static List<Function> occurrences(final Graph graph, final String name) {
        return assertInstanceOf(TranslationUnit.class,graph.root()).functions().stream()
            .filter(fn -> fn.name().equals(name)).toList();
    }

    private static DeclarationEntity assertOneEntity(final Graph graph, final List<Function> members) {
        assertFalse(members.isEmpty());
        final var entity = graph.declarationEntity(members.getFirst()).orElseThrow();
        assertEquals(List.copyOf(members),graph.entityOccurrences(entity));
        for (final var member : members) {
            assertSame(entity,graph.declarationEntity(member).orElseThrow());
            assertEquals(List.of(entity),targets(graph,member,Relation.HAS_ENTITY));
        }
        return entity;
    }
}
