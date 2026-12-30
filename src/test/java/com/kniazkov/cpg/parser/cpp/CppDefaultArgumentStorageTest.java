/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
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

class CppDefaultArgumentStorageTest {
    static final String FORMS = "int next(); int ordinary(int a = 1, int b = next()); "
        + "int (*p)(int = 4); typedef int F(int = 5); void nested(int (*cb)(int n = 6)); "
        + "int *addr; void ptr(int *p = addr); int def(int a = 2){return a;} int use(){return def(3);}";
    static final String AMBIGUOUS = "typedef int T; int V; int typed(int(T) = 0); int named(int(V) = 2); "
        + "int grouped(int(x) = 3); int tail();";
    static final String DEFERRED = "int next(); int x; int f(int a = next(), int b = x, int c = 2); "
        + "int use(){return next();} int full(){return f(1,2,3);} int absent(){return f();}";
    static final String DAMAGED = "int bad(int n = ); int tail(int x = 4); int after(){return tail(5);}";

    @Test
    void exactGoatKeepsTwoDistinctWrittenDefaultsAndUnchangedFunctionType() throws Exception {
        final var path = Path.of("src/test/resources/fixtures/cpp/03/functions/default-arguments.cpp");
        final String source = Files.readString(path);
        assertEquals("int f(int, int = 3); int f(int = 1, int);\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(new StringSource(path.toString(),source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var fs = ((TranslationUnit)graph.root()).functions();
                assertEquals(2,fs.size());
                assertNotSame(fs.getFirst(),fs.getLast());
                final var first = fs.getFirst().parameters();
                final var second = fs.getLast().parameters();
                assertEquals(2,first.size());
                assertEquals(2,second.size());
                assertTrue(first.getFirst().defaultArgument().isEmpty());
                assertTrue(second.getLast().defaultArgument().isEmpty());
                assertDefault(graph,source,first.getLast(),"int = 3","3");
                assertDefault(graph,source,second.getFirst(),"int = 1","1");
                assertEquals(path.toString(),first.getLast().fragment().orElseThrow().source().name());
                for (final var parameter : List.of(first.getFirst(),first.getLast(),second.getFirst(),second.getLast())) {
                    assertEquals("int",parameter.typeSpelling());
                    assertEquals("int",parameter.normalizedType());
                    assertTrue(parameter.name().isEmpty());
                    assertEquals(NameOrder.ABSENT,NameOrder.from(parameter));
                    assertEquals(ComputedType.Kind.INT,type(graph,parameter).kind());
                }
                assertSame(graph.functionType(fs.getFirst()).orElseThrow(),graph.functionType(fs.getLast()).orElseThrow());
                assertSame(graph.declarationEntity(fs.getFirst()).orElseThrow(),graph.declarationEntity(fs.getLast()).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void namedNestedAndTypedefDefaultsRetainPhysicalSyntaxWithoutJoiningTypeSpelling() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(FORMS);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var params = function(graph,"ordinary").parameters();
                assertDefault(graph,FORMS,params.getFirst(),"int a = 1","1");
                assertDefault(graph,FORMS,params.getLast(),"int b = next()","next()");
                for (final var param : params) {
                    assertEquals("int",param.typeSpelling());
                    final int nameEnd = FORMS.indexOf(param.name().orElseThrow() + " =",param.fragment().orElseThrow().begin().offset()) + param.name().orElseThrow().length();
                    assertEquals(nameEnd,graph.property(param,Properties.DECLARATION_OFFSET).orElseThrow());
                    assertEquals(NameOrder.from(param).ordinal()+1,NameOrder.from(param).declaration());
                }
                for (final var name : List.of("p","F")) {
                    final var object = CppSameUnqualifiedNameStatementTest.objects(graph,name).getFirst();
                    final var suffix = object.modifiers().stream().filter(FunctionSuffix.class::isInstance)
                        .map(FunctionSuffix.class::cast).findFirst().orElseThrow();
                    assertDefault(graph,FORMS,suffix.parameters().getFirst(),name.equals("p") ? "int = 4" : "int = 5",name.equals("p") ? "4" : "5");
                }
                final var outer = function(graph,"nested").parameters().getFirst();
                final var nested = outer.declarator().orElseThrow().modifiers().stream().filter(FunctionSuffix.class::isInstance)
                    .map(FunctionSuffix.class::cast).findFirst().orElseThrow().parameters().getFirst();
                assertDefault(graph,FORMS,nested,"int n = 6","6");
                assertEquals("int (*cb)(int n = 6)",text(FORMS,outer));
                assertTrue(outer.defaultArgument().isEmpty());
                assertFalse(outer.typeSpelling().contains("="));
                assertFalse(outer.normalizedType().contains("="));
                assertEquals(ComputedType.Kind.POINTER,type(graph,outer).kind());
                final var ptr = function(graph,"ptr").parameters().getFirst();
                assertDefault(graph,FORMS,ptr,"int *p = addr","addr");
                assertEquals("int *",ptr.typeSpelling());
                final var def = function(graph,"def");
                assertDefault(graph,FORMS,def.parameters().getFirst(),"int a = 2","2");
                final var call = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"use")));
                assertEquals(List.of(def),targets(graph,call,Relation.CALLS));
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(List.of("4","5","6"),reports.stream().map(d -> text(FORMS,d)).toList());
                assertTrue(reports.stream().allMatch(d -> d.code().equals("syntax.invalidDefaultArgumentPlacement")));
            }
        }
    }

    @Test
    void actualAlternativesOwnDifferentDefaultChildrenAndSelectionRetainsTheWrittenExpression() throws Exception {
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var parser = new Parser(Language.CPP03)) {
            final var raw = syntax.parse(AMBIGUOUS);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final var owner : List.of("typed","named","grouped")) {
                    final var choice = assertInstanceOf(AmbiguousParameter.class,function(graph,owner).parameters().getFirst());
                    final var first = choice.typeAlternative().defaultArgument().orElseThrow();
                    final var second = choice.nameAlternative().defaultArgument().orElseThrow();
                    assertNotSame(first,second);
                    assertSame(choice.typeAlternative(),graph.parent(first).orElseThrow());
                    assertSame(choice.nameAlternative(),graph.parent(second).orElseThrow());
                    assertEquals(first.fragment(),second.fragment());
                    assertTrue(choice.defaultArgument().isEmpty());
                }
            }
            final var analyzed = parser.parse(AMBIGUOUS);
            for (final var graph : List.of(analyzed,CppFunctionTypeTest.roundTrip(analyzed))) {
                final var typed = function(graph,"typed").parameters().getFirst();
                assertDefault(graph,AMBIGUOUS,typed,"int(T) = 0","0");
                assertTrue(typed.name().isEmpty());
                assertEquals(ComputedType.Kind.POINTER,type(graph,typed).kind());
                for (final var name : List.of("named","grouped")) {
                    final var parameter = function(graph,name).parameters().getFirst();
                    assertTrue(parameter.isParenthesizedNameProved());
                    assertDefault(graph,AMBIGUOUS,parameter,name.equals("named") ? "int(V) = 2" : "int(x) = 3",name.equals("named") ? "2" : "3");
                    assertEquals(ComputedType.Kind.INT,type(graph,parameter).kind());
                    assertEquals(parameter.declarator().orElseThrow().fragment().orElseThrow().end().offset(),graph.property(parameter,Properties.DECLARATION_OFFSET).orElseThrow());
                }
            }
        }
    }

    @Test
    void selectedProductsBindSimpleDefaultNamesWithoutExecutionAndExplicitCallsRemainIndependent() throws Exception {
        for (final var selected : List.of(List.of(AnalysisResult.REFERS_TO),List.of(AnalysisResult.HAS_TYPE),
            List.of(AnalysisResult.CALL_LOOKUP),List.of(AnalysisResult.CALLS),List.<AnalysisResult>of())) {
            final var builder = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) builder.analysis(selected.toArray(AnalysisResult[]::new));
            try (var parser = new Parser(builder.build())) {
                final var raw = parser.parse(DEFERRED);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var f = function(graph,"f");
                    final var first = assertInstanceOf(NamedCall.class,f.parameters().getFirst().defaultArgument().orElseThrow());
                    final var second = assertInstanceOf(Variable.class,f.parameters().get(1).defaultArgument().orElseThrow());
                    assertTrue(targets(graph,first,Relation.CALLS).isEmpty());
                    assertTrue(targets(graph,first,Relation.REFERS_TO).isEmpty());
                    final boolean typed = selected.isEmpty() || selected.contains(AnalysisResult.HAS_TYPE)
                        || selected.contains(AnalysisResult.CALLS);
                    if (typed || selected.contains(AnalysisResult.CALL_LOOKUP)) {
                        assertEquals(List.of(function(graph,"next")),graph.callLookup(first).orElseThrow().candidates());
                    } else assertFalse(graph.hasCallLookupFacts(first));
                    if (typed) {
                        assertEquals(List.of(function(graph,"next")),targets(graph,first,Relation.DEFAULT_CALL_TARGET));
                        assertEquals(ComputedType.Kind.INT,type(graph,first).kind());
                    } else {
                        assertTrue(targets(graph,first,Relation.DEFAULT_CALL_TARGET).isEmpty());
                        assertTrue(targets(graph,first,Relation.HAS_TYPE).isEmpty());
                    }
                    if (typed || selected.contains(AnalysisResult.REFERS_TO)) {
                        final var global = graph.treeNodes().stream().filter(Declarator.class::isInstance)
                            .map(Declarator.class::cast).filter(d -> d.name().equals("x")).findFirst().orElseThrow();
                        assertEquals(List.of(global), targets(graph, second, Relation.REFERS_TO));
                    } else assertTrue(targets(graph,second,Relation.REFERS_TO).isEmpty());
                    if (typed) assertEquals(ComputedType.Kind.INT, type(graph, second).kind());
                    else assertTrue(targets(graph,second,Relation.HAS_TYPE).isEmpty());
                    assertTrue(graph.incoming(first,Relation.CFG_EVALUATES).isEmpty());
                    assertTrue(graph.incoming(first,Relation.DFG_RETURN).isEmpty());
                    final var body = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"use")));
                    final var full = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"full")));
                    final var absent = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"absent")));
                    assertEquals(3,full.arguments().size());
                    assertTrue(absent.arguments().isEmpty());
                    if (selected.isEmpty() || selected.contains(AnalysisResult.CALLS)) {
                        assertEquals(List.of(f),targets(graph,absent,Relation.CALLS));
                        final var plan = graph.effectiveArguments(absent).orElseThrow();
                        assertEquals(EffectiveArguments.Status.COMPLETE,plan.status());
                        assertEquals(3,plan.slots().size());
                        for (int index = 0; index < 3; index++) {
                            final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,plan.slots().get(index));
                            assertSame(f.parameters().get(index),slot.parameter());
                            assertSame(slot.parameter().defaultArgument().orElseThrow(),slot.source());
                            assertTrue(graph.parent(slot.application()).isEmpty());
                        }
                        final var explicit = graph.effectiveArguments(full).orElseThrow();
                        assertEquals(3,explicit.slots().size());
                        for (int index = 0; index < 3; index++)
                            assertSame(full.arguments().get(index),assertInstanceOf(EffectiveArguments.Written.class,explicit.slots().get(index)).source());
                        assertEquals(List.of(function(graph,"next")),targets(graph,body,Relation.CALLS));
                        assertEquals(List.of(f),targets(graph,full,Relation.CALLS));
                    } else {
                        assertTrue(targets(graph,absent,Relation.CALLS).isEmpty());
                        assertFalse(graph.hasEffectiveArgumentFacts(absent));
                        assertFalse(graph.hasEffectiveArgumentFacts(full));
                    }
                }
            }
        }
    }

    @Test
    void malformedDefaultRetainsErrorChildAndFollowingDeclarationAndHistoricalJsonReads() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(DAMAGED);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var bad = function(graph,"bad").parameters().getFirst();
                final var error = assertInstanceOf(ErrorExpression.class,bad.defaultArgument().orElseThrow());
                assertSame(bad,graph.parent(error).orElseThrow());
                assertEquals("missingExpression",error.code());
                assertEquals("",text(DAMAGED,error));
                assertEquals(DAMAGED.indexOf(')'),error.fragment().orElseThrow().begin().offset());
                assertEquals(List.of("missingExpression"),DiagnosticCollector.collect(graph).stream().map(Diagnostic::code).toList());
                final var tail = function(graph,"tail");
                assertDefault(graph,DAMAGED,tail.parameters().getFirst(),"int x = 4","4");
                final var call = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"after")));
                assertEquals(List.of(tail),targets(graph,call,Relation.CALLS));
            }
        }
        final var legacy = Graph.builder().setRoot(new Parameter(null,"int","int","x")).create();
        final String json = GraphSerializer.serialize(legacy);
        assertFalse(json.contains("defaultArgument"));
        final var restored = GraphDeserializer.deserializeOrThrow(json);
        assertTrue(assertInstanceOf(Parameter.class,restored.root()).defaultArgument().isEmpty());
        assertEquals(json,GraphSerializer.serialize(restored));
    }

    @Test
    void crossSourceDefaultKeepsTokenOrderWithoutFabricatingPhysicalRange() throws Exception {
        final String source = "int f(int x =\n#include \"value.h\"\n); int tail(int y = 2);";
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("value.h","4\n"))).build();
        try (var parser = new Parser(config)) {
            final var raw = parser.parse(new StringSource("main.cpp",source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var parameter = function(graph,"f").parameters().getFirst();
                assertEquals("x",parameter.name().orElseThrow());
                assertEquals("int",parameter.typeSpelling());
                assertTrue(parameter.fragment().isEmpty());
                assertTrue(graph.property(parameter,Properties.DECLARATION_OFFSET).isEmpty());
                assertEquals(NameOrder.from(parameter).ordinal()+1,NameOrder.from(parameter).declaration());
                final var argument = parameter.defaultArgument().orElseThrow();
                assertSame(parameter,graph.parent(argument).orElseThrow());
                assertEquals("value.h",argument.fragment().orElseThrow().source().name());
                assertEquals(4,assertInstanceOf(IntegerLiteral.class,argument).value());
                assertDefault(graph,source,function(graph,"tail").parameters().getFirst(),"int y = 2","2");
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    private static void assertDefault(final Graph graph, final String source, final Parameter parameter,
                                      final String written, final String argument) {
        final var child = parameter.defaultArgument().orElseThrow();
        assertEquals(written,text(source,parameter));
        assertEquals(argument,text(source,child));
        assertEquals(List.of(child),parameter.children(Identifiers.DEFAULT_ARGUMENT));
        assertSame(parameter,graph.parent(child).orElseThrow());
    }
}
