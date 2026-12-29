/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.AnalysisPipeline;
import com.kniazkov.cpg.analysis.CppAlternativeResolver;
import com.kniazkov.cpg.analysis.GraphTreeReplacer;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppTypeId;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.Typeid;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppParenthesizedParameterTest {

    @Test
    void exactIssueHasTwoActualSyntaxAlternativesAndOneCommittedFunctionParameter() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/parenthesized-parameter.cpp"));
        assertEquals("typedef int C; void take(int(C)); int make(C); void g() { take(make); }\n",source);
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var full = new Parser(Language.CPP03)) {
            final var pending = syntax.parse(source);
            for (final var graph : List.of(pending,CppFunctionTypeTest.roundTrip(pending))) {
                final var choice = assertInstanceOf(AmbiguousParameter.class,function(graph,"take").parameters().getFirst());
                assertEquals("int(C)",text(source,choice));
                assertTrue(choice.name().isEmpty());
                assertEquals(2,choice.alternatives().size());
                final var named = choice.nameAlternative();
                final var typed = choice.typeAlternative();
                assertNotSame(named,typed);
                assertSame(choice,graph.parent(named).orElseThrow());
                assertSame(choice,graph.parent(typed).orElseThrow());
                assertEquals("C",named.name().orElseThrow());
                assertEquals("(C)",text(source,named.declarator().orElseThrow().group().orElseThrow()));
                assertEquals("int(C)",text(source,named));
                assertEquals("int(C)",text(source,typed));
                assertTrue(typed.name().isEmpty());
                final var actual = inner(typed);
                assertEquals("C",text(source,actual));
                assertEquals("C",text(source,actual.typeIdentifier().orElseThrow()));
                assertEquals(NameOrder.from(named).ordinal(),NameOrder.from(actual.typeIdentifier().orElseThrow()).ordinal());
                assertTrue(graph.treeNodes().stream().allMatch(n -> targets(graph,n,Relation.HAS_TYPE).isEmpty()));
            }
            final var raw = full.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var take = function(graph,"take");
                final var make = function(graph,"make");
                final var param = take.parameters().getFirst();
                final var alias = object(graph,"C");
                assertFalse(param instanceof AmbiguousParameter);
                assertTrue(param.name().isEmpty());
                assertEquals("int(C)",text(source,param));
                final var pointer = type(graph,param);
                assertEquals(ComputedType.Kind.POINTER,pointer.kind());
                final var written = assertInstanceOf(ComputedType.class,target(graph,param,Relation.HAS_WRITTEN_TYPE));
                assertSame(graph.functionType(make).orElseThrow(),written);
                assertSame(written,element(graph,pointer));
                assertEquals(List.of(pointer),CppFunctionTypeTest.signature(graph,take).parameters());
                final var actual = inner(param);
                assertTrue(actual.name().isEmpty());
                assertEquals(List.of(alias),targets(graph,actual.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertSame(type(graph,alias),type(graph,actual));
                assertTrue(graph.incoming(actual,Relation.DECLARES).isEmpty());
                assertTrue(graph.incoming(param,Relation.DECLARES).isEmpty());
                assertSame(type(graph,alias),graph.functionSignature(written).orElseThrow().result());
                assertEquals(List.of(type(graph,alias)),graph.functionSignature(written).orElseThrow().parameters());
                final var call = call(graph,"take");
                assertEquals("take(make)",text(source,call));
                final var argument = assertInstanceOf(Variable.class,call.arguments().getFirst());
                assertEquals(List.of(make),targets(graph,argument,Relation.REFERS_TO));
                assertTrue(targets(graph,argument,Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,call,Relation.CALLS).isEmpty()); // Function decay is not proved by a type-name choice.
                assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void knownTypeExtraGroupingPrototypeAndDefinitionShareSignatureAndSelectVisibleDefinition() throws Exception {
        final String source = "typedef int C; void f(int((C))); void f(int (*)(C)) {} "
            + "int *make(C); void ptr(int *(C)); int makeInt(C); "
            + "void unique(int(C)); void run(){ unique(&makeInt); f(&makeInt); }";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var occurrences = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                    .filter(fn -> fn.name().equals("f")).toList();
                assertEquals(2,occurrences.size());
                assertNotSame(occurrences.getFirst(),occurrences.getLast());
                final var first = occurrences.stream().filter(fn -> fn.bodyOptional().isEmpty()).findFirst().orElseThrow();
                final var last = occurrences.stream().filter(fn -> fn.bodyOptional().isPresent()).findFirst().orElseThrow();
                assertSame(graph.functionType(first).orElseThrow(),graph.functionType(last).orElseThrow());
                assertEquals("int((C))",text(source,first.parameters().getFirst()));
                assertTrue(first.parameters().getFirst().name().isEmpty());
                assertEquals("C",text(source,inner(first.parameters().getFirst()).typeIdentifier().orElseThrow()));
                assertEquals("int (*)(C)",text(source,last.parameters().getFirst()));
                final var ptr = type(graph,function(graph,"ptr").parameters().getFirst());
                assertSame(graph.functionType(function(graph,"make")).orElseThrow(),element(graph,ptr));
                final var unique = function(graph,"unique");
                assertEquals(List.of(unique),targets(graph,call(graph,"unique"),Relation.CALLS));
                final var resolved = call(graph,"f");
                assertEquals(List.of(first,last),graph.callLookup(resolved).orElseThrow().candidates());
                assertEquals(List.of(last),targets(graph,resolved,Relation.CALLS));
                assertSame(type(graph,last),type(graph,resolved));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void valueAbsentLaterAndEarlierParameterNamesChooseGroupedDeclaration() throws Exception {
        final String source = "typedef int C; int V; void named(int(x)){x;} void value(int(V)){V;} "
            + "void before(int(Later)){Later;} typedef int Later; void after(int(Later)); "
            + "void duplicate(int C,int(C)){} int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final String owner : List.of("named","value","before")) {
                    final var fn = function(graph,owner);
                    final var parameter = fn.parameters().getFirst();
                    assertTrue(parameter.isParenthesizedNameProved());
                    assertEquals(ComputedType.Kind.INT,type(graph,parameter).kind());
                    assertSame(type(graph,parameter),CppFunctionTypeTest.signature(graph,fn).parameters().getFirst());
                    final var use = assertInstanceOf(Variable.class,assertInstanceOf(ExpressionStatement.class,fn.body().statements().getFirst()).expression().orElseThrow());
                    assertEquals(List.of(parameter),targets(graph,use,Relation.REFERS_TO));
                }
                final var after = function(graph,"after").parameters().getFirst();
                assertTrue(after.name().isEmpty());
                assertEquals(ComputedType.Kind.POINTER,type(graph,after).kind());
                final var duplicate = function(graph,"duplicate");
                assertEquals("C",duplicate.parameters().getLast().name().orElseThrow());
                assertTrue(duplicate.parameters().getLast().isParenthesizedNameProved());
                assertTrue(graph.functionType(duplicate).isEmpty());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("scope.duplicateParameterName"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("C"),errors.getFirst().parameters());
                assertEquals("int(C)",text(source,errors.getFirst()));
                assertEquals("int tail();",text(source,function(graph,"tail")));
            }
        }
    }

    @Test
    void conflictingCategoryRetainsAlternativesAndPossibleNameShadowsWithoutFakeType() throws Exception {
        final String source = "typedef int C; int C; void take(int(C), C later){C;} "
            + "void run(){take(1,2);} int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var take = function(graph,"take");
                final var choice = assertInstanceOf(AmbiguousParameter.class,take.parameters().getFirst());
                assertTrue(choice.name().isEmpty());
                assertTrue(targets(graph,choice,Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,choice.typeAlternative(),Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,choice.nameAlternative(),Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.incoming(choice.nameAlternative(),Relation.DECLARES).isEmpty());
                assertTrue(graph.functionType(take).isEmpty());
                final var later = take.parameters().getLast();
                assertTrue(targets(graph,later,Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,later.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                final var value = assertInstanceOf(Variable.class,assertInstanceOf(ExpressionStatement.class,take.body().statements().getFirst()).expression().orElseThrow());
                assertTrue(targets(graph,value,Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph,call(graph,"take"),Relation.CALLS).isEmpty());
                assertEquals("int tail();",text(source,function(graph,"tail")));
            }
        }
    }

    @Test
    void macroRangeAndSelectiveReferencesKeepRealInnerTypeName() throws Exception {
        final String source = "typedef int C;\n#define NAME C\nvoid take(int(NAME));\n";
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build())) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var param = function(graph,"take").parameters().getFirst();
                    assertTrue(param.name().isEmpty());
                    assertEquals("int(NAME)",text(source,param));
                    final var id = inner(param).typeIdentifier().orElseThrow();
                    assertEquals("C",id.name());
                    assertEquals("NAME",text(source,id));
                    assertEquals(List.of(object(graph,"C")),targets(graph,id,Relation.REFERS_TO));
                    if (config.analysisMode() != ParserConfiguration.AnalysisMode.FULL) {
                        assertTrue(graph.treeNodes().stream().allMatch(n -> targets(graph,n,Relation.HAS_TYPE).isEmpty()));
                    }
                }
            }
        }
    }

    @Test
    void existingAbstractTypeIdsUseTypeNamesNotParameterNames() throws Exception {
        final String source = "typedef int C; void f(){sizeof(int (*)(C)); typeid(int(C)); sizeof(int (*)(Missing));}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var ids = graph.treeNodes().stream().filter(CppTypeId.class::isInstance).map(CppTypeId.class::cast).toList();
                assertEquals(3,ids.size());
                for (final var id : ids) {
                    final var clause = id.declarator().orElseThrow().modifiers().stream().filter(FunctionSuffix.class::isInstance)
                        .map(FunctionSuffix.class::cast).findFirst().orElseThrow();
                    final var param = clause.parameters().getFirst();
                    assertTrue(param.name().isEmpty());
                    if (param.typeName().equals("C")) {
                        assertEquals(List.of(object(graph,"C")),targets(graph,param.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                        assertSame(type(graph,object(graph,"C")),type(graph,param));
                        if (text(source,id).contains("*")) {
                            final var t = type(graph,id);
                            assertEquals(ComputedType.Kind.POINTER,t.kind());
                            final var signature = graph.functionSignature(element(graph,t)).orElseThrow();
                            assertEquals(List.of(type(graph,object(graph,"C"))),signature.parameters());
                        } else {
                            // The bare function type-id is written syntax;
                            // standalone function type computation is still
                            // outside the prior recursive type-id profile.
                            assertEquals("int(C)",text(source,id));
                            assertTrue(targets(graph,id,Relation.HAS_TYPE).isEmpty());
                        }
                    } else {
                        assertTrue(targets(graph,id,Relation.HAS_TYPE).isEmpty());
                        assertTrue(targets(graph,param.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                    }
                }
                assertEquals(2,graph.treeNodes().stream().filter(Sizeof.class::isInstance).count());
                assertEquals(1,graph.treeNodes().stream().filter(Typeid.class::isInstance).count());
            }
        }
    }

    @Test
    void legacyUnorderedAndUnprovedGroupedSyntaxCannotClaimATypeOrCall() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        try (var parser = new Parser(config);
             var workers = java.util.concurrent.Executors.newFixedThreadPool(1)) {
            final var raw = parser.parse("void f(int(C)); void run(){f(1);}");
            final var candidate = assertInstanceOf(AmbiguousParameter.class,function(raw,"f").parameters().getFirst());
            final var legacy = Graph.builder().setRoot(new TranslationUnit(null,((TranslationUnit)raw.root()).functions(),
                List.of(new CppClass(null,"C",List.of())))).create();
            assertFalse(((TranslationUnit)legacy.root()).declarationSequenceKnown());
            final var unresolved = CppAlternativeResolver.resolve(CppFunctionTypeTest.roundTrip(legacy));
            assertInstanceOf(AmbiguousParameter.class,function(unresolved,"f").parameters().getFirst());
            // Simulate old syntax snapshots that stored only the grouped
            // branch. A missing proof marker is not proof of its category.
            final var old = GraphTreeReplacer.replace(raw,Map.of(candidate,candidate.nameAlternative())).orElseThrow();
            final var prepared = AnalysisPipeline.forLanguage(Language.CPP03).run(CppFunctionTypeTest.roundTrip(old),
                ParserConfiguration.builder(Language.CPP03).build(),workers);
            final var param = function(prepared,"f").parameters().getFirst();
            assertTrue(param.isUnprovedParenthesizedName());
            assertTrue(targets(prepared,param,Relation.HAS_TYPE).isEmpty());
            assertTrue(prepared.functionType(function(prepared,"f")).isEmpty());
            assertTrue(targets(prepared,call(prepared,"f"),Relation.CALLS).isEmpty());
        }
    }

    static Parameter inner(final Parameter parameter) {
        final var suffix = parameter.declarator().orElseThrow().modifiers().stream().filter(FunctionSuffix.class::isInstance)
            .map(FunctionSuffix.class::cast).findFirst().orElseThrow();
        assertEquals(1,suffix.parameters().size());
        return suffix.parameters().getFirst();
    }

    static NamedCall call(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(n -> n.name().equals(name)).findFirst().orElseThrow();
    }
}
