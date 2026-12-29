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
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppFunctionTypedefTypeTest {
    private static final Path FIXTURE = Path.of("src/test/resources/fixtures/cpp/03/functions/function-typedef-types.cpp");

    @Test
    void exactFixtureSharesCanonicalFunctionTypeAcrossChainAndEquivalentAlias() throws Exception {
        final String source = Files.readString(FIXTURE);
        assertEquals("typedef int F(int); typedef F G; typedef int G(int); G *p; G &r = *p;\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var f = object(graph,"F");
                final var gs = named(graph,"G");
                assertEquals(2,gs.size());
                assertNotSame(gs.getFirst(),gs.getLast());
                assertEquals("F(int)",text(source,f));
                assertEquals("G",text(source,gs.getFirst()));
                assertEquals("G(int)",text(source,gs.getLast()));
                final var type = type(graph,f);
                assertEquals(ComputedType.Kind.FUNCTION,type.kind());
                final var signature = graph.functionSignature(type).orElseThrow();
                assertEquals(ComputedType.Kind.INT,signature.result().kind());
                assertEquals(List.of(signature.result()),signature.parameters());
                assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(f).orElseThrow());
                assertTrue(graph.functionType(f).isEmpty()); // Alias type, not a named function.
                for (final var g : gs) {
                    assertSame(type,type(graph,g));
                    assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(g).orElseThrow());
                    assertTrue(graph.functionType(g).isEmpty());
                }
                assertEquals(List.of(f),targets(graph,baseName(graph,gs.getFirst()),Relation.REFERS_TO));
                assertEquals("F",text(source,baseName(graph,gs.getFirst())));
                final var p = object(graph,"p");
                final var r = object(graph,"r");
                assertEquals("*p",text(source,p));
                assertEquals("&r = *p",text(source,r));
                assertEquals(ComputedType.Kind.POINTER,type(graph,p).kind());
                assertEquals(ComputedType.Kind.REFERENCE,type(graph,r).kind());
                assertSame(type,element(graph,type(graph,p)));
                assertSame(type,element(graph,type(graph,r)));
                assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(p).orElseThrow());
                assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(r).orElseThrow());
                assertTrue(graph.functionType(p).isEmpty());
                assertTrue(graph.functionType(r).isEmpty());
                assertEquals(List.of(gs.getFirst()),targets(graph,baseName(graph,p),Relation.REFERS_TO));
                assertEquals(List.of(gs.getFirst()),targets(graph,baseName(graph,r),Relation.REFERS_TO));
                assertEquals("G",text(source,baseName(graph,p)));
                assertEquals("G",text(source,baseName(graph,r)));
                final var deref = assertInstanceOf(Dereference.class,r.initializer().orElseThrow());
                assertSame(type,type(graph,deref));
                assertEquals(List.of(p),targets(graph,deref.operand(),Relation.REFERS_TO));
                assertTrue(targets(graph,r,Relation.HAS_CONVERSION).isEmpty()); // No reference-binding proof.
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void parametersAdjustBareAliasesAndKeepReferenceAndPointerWrappersDistinct() throws Exception {
        final String source = "typedef int F(int); typedef F *P; typedef F &R; "
            + "void direct(F cb); void pointer(F *cb); void explicitFn(int cb(int)); void pointerAlias(P cb); "
            + "void ref(F &cb){cb;} void refAlias(R cb); int explicitTarget(int x); P p=&explicitTarget;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var alias = type(graph,object(graph,"F"));
                final var pointer = type(graph,object(graph,"P"));
                final var ref = type(graph,object(graph,"R"));
                assertEquals(ComputedType.Kind.POINTER,pointer.kind());
                assertEquals(ComputedType.Kind.REFERENCE,ref.kind());
                assertSame(alias,element(graph,pointer));
                assertSame(alias,element(graph,ref));
                final var direct = function(graph,"direct");
                final var signature = graph.functionType(direct).orElseThrow();
                assertSame(alias,graph.parameterWrittenType(direct.parameters().getFirst()).orElseThrow());
                assertSame(pointer,type(graph,direct.parameters().getFirst()));
                for (final var name : List.of("pointer","explicitFn","pointerAlias")) {
                    final var f = function(graph,name);
                    assertSame(signature,graph.functionType(f).orElseThrow(),name);
                    assertSame(pointer,type(graph,f.parameters().getFirst()));
                }
                assertSame(alias,graph.parameterWrittenType(function(graph,"explicitFn").parameters().getFirst()).orElseThrow());
                assertTrue(targets(graph,function(graph,"pointer").parameters().getFirst(),Relation.HAS_WRITTEN_TYPE).isEmpty());
                final var refFunction = function(graph,"ref");
                assertSame(ref,type(graph,refFunction.parameters().getFirst()));
                assertSame(ref,type(graph,function(graph,"refAlias").parameters().getFirst()));
                assertSame(graph.functionType(refFunction).orElseThrow(),graph.functionType(function(graph,"refAlias")).orElseThrow());
                final var read = assertInstanceOf(ExpressionStatement.class,refFunction.body().statements().getFirst()).expression().orElseThrow();
                assertTrue(targets(graph,read,Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.incoming(read,Relation.DFG_READ).isEmpty());
                final var explicitTarget = function(graph,"explicitTarget");
                assertSame(alias,graph.functionType(explicitTarget).orElseThrow());
                final var p = object(graph,"p");
                assertSame(pointer,type(graph,p));
                assertSame(pointer,type(graph,p.initializer().orElseThrow()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void orderedRepeatedParameterSlotsAndRecursiveResultsAreCanonical() throws Exception {
        final String source = "typedef int F(int,double,int); typedef int G(int,double,int); typedef int H(int,int,double); "
            + "typedef int (*R())[3]; R *p; int (*explicitResult())[3]; typedef int Zero(void); typedef int Empty();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var f = type(graph,object(graph,"F"));
                final var signature = graph.functionSignature(f).orElseThrow();
                assertEquals(List.of(ComputedType.Kind.INT,ComputedType.Kind.DOUBLE,ComputedType.Kind.INT),
                    signature.parameters().stream().map(ComputedType::kind).toList());
                assertSame(signature.parameters().getFirst(),signature.parameters().getLast());
                assertSame(f,type(graph,object(graph,"G")));
                assertNotSame(f,type(graph,object(graph,"H")));
                final var r = type(graph,object(graph,"R"));
                final var rs = graph.functionSignature(r).orElseThrow();
                assertEquals(List.of(),rs.parameters());
                assertEquals(ComputedType.Kind.POINTER,rs.result().kind());
                assertEquals(BigInteger.valueOf(3),element(graph,rs.result()).arrayBound().orElseThrow());
                assertSame(r,element(graph,type(graph,object(graph,"p"))));
                assertSame(r,graph.functionType(function(graph,"explicitResult")).orElseThrow());
                final var zero = type(graph,object(graph,"Zero"));
                assertEquals(List.of(),graph.functionSignature(zero).orElseThrow().parameters());
                assertSame(zero,type(graph,object(graph,"Empty")));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void repeatedFunctionAliasesCompareExactTypeAndReferenceOnlyUsesSameProof() throws Exception {
        final String source = "typedef int F(int); typedef F G; typedef int G(int); G *before; "
            + "typedef int G(long); G *unknown; F *known;";
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build())) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var gs = named(graph,"G");
                    assertEquals(3,gs.size());
                    final var before = object(graph,"before");
                    final var unknown = object(graph,"unknown");
                    final var known = object(graph,"known");
                    assertEquals(List.of(gs.getFirst()),targets(graph,baseName(graph,before),Relation.REFERS_TO));
                    assertTrue(targets(graph,baseName(graph,unknown),Relation.REFERS_TO).isEmpty());
                    assertEquals(List.of(object(graph,"F")),targets(graph,baseName(graph,known),Relation.REFERS_TO));
                    if (config.analysisMode()==ParserConfiguration.AnalysisMode.FULL) {
                        assertSame(type(graph,gs.getFirst()),type(graph,gs.get(1)));
                        assertNotSame(type(graph,gs.getFirst()),type(graph,gs.getLast()));
                        assertSame(type(graph,before),type(graph,known));
                        assertTrue(targets(graph,unknown,Relation.HAS_TYPE).isEmpty());
                        final var errors = DiagnosticCollector.collect(graph);
                        assertEquals(List.of("type.conflictingTypedef"),errors.stream().map(Diagnostic::code).toList());
                        assertEquals("G(long)",text(source,errors.getFirst()));
                    } else {
                        assertTrue(graph.treeNodes().stream().allMatch(n -> targets(graph,n,Relation.HAS_TYPE).isEmpty()));
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void bareNonTypedefClassifiesOnlyWithProvedAliasWhileOtherRestrictionsRemainProved() throws Exception {
        final String source = "typedef int F(int); F bare; F *p; F *array[2]; F invalid[2]; "
            + "F forbidden(); F *good(); F &reference(); "
            + "typedef int Variadic(...); Variadic *unknown; typedef int U(Missing); U *unproved; "
            + "typedef const F CV; CV *qualified; int run(){bare(1);return 0;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var type = type(graph,object(graph,"F"));
                final var bare = function(graph,"bare");
                assertEquals(List.of(object(graph,"F")),targets(graph,bare.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertTrue(bare.aliasDeclarator().isPresent());
                assertTrue(bare.parameters().isEmpty());
                assertSame(type,graph.functionType(bare).orElseThrow());
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(n -> n.name().equals("bare")).findFirst().orElseThrow();
                assertEquals("bare(1)",text(source,call));
                assertSame(graph.functionSignature(type).orElseThrow().result(),type(graph,call));
                assertEquals(List.of(bare),targets(graph,call,Relation.CALLS));
                final var pointer = type(graph,object(graph,"p"));
                assertEquals(ComputedType.Kind.POINTER,pointer.kind());
                assertSame(type,element(graph,pointer));
                final var array = type(graph,object(graph,"array"));
                assertEquals(BigInteger.TWO,array.arrayBound().orElseThrow());
                assertSame(pointer,element(graph,array));
                assertSame(pointer,type(graph,function(graph,"good")));
                final var reference = type(graph,function(graph,"reference"));
                assertEquals(ComputedType.Kind.REFERENCE,reference.kind());
                assertSame(type,element(graph,reference));
                for (final var name : List.of("invalid","Variadic","unknown","U","unproved","CV","qualified")) {
                    assertTrue(targets(graph,object(graph,name),Relation.HAS_TYPE).isEmpty(),name);
                }
                final var forbidden = function(graph,"forbidden");
                assertTrue(targets(graph,forbidden,Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.functionType(forbidden).isEmpty());
                assertTrue(graph.property(forbidden,Properties.INVALID_FUNCTION_TYPE).orElse(false));
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidArrayElement","type.invalidFunctionResult"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(List.of("FUNCTION_ELEMENT"),List.of("FUNCTION_RESULT")),errors.stream().map(Diagnostic::parameters).toList());
                assertEquals(List.of("[2]","F"),errors.stream().map(n -> text(source,n)).toList());
            }
        }
    }

    @Test
    void exactOriginalCorpusAliasPrototypeAndDefinitionAgreeAndSelectVisibleDefinition() throws Exception {
        final Path file = Path.of("specifications/cpp/03/tests/8.3.5-7/t_8_3_5_7_001.cpp");
        final String source = Files.readString(file);
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert","void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of())).build();
        try (var parser = new Parser(config)) {
            final var raw = parser.parse(new StringSource(file.toString(),source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var alias = object(graph,"F");
                final var occurrences = ((TranslationUnit)graph.root()).functions().stream()
                    .filter(f -> f.name().equals("f")).toList();
                assertEquals(2,occurrences.size());
                final var bare = occurrences.getFirst();
                final var defined = occurrences.getLast();
                assertEquals("F",text(source,bare.typeIdentifier().orElseThrow()));
                assertEquals(List.of(alias),targets(graph,bare.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals("F f;",text(source,bare));
                assertEquals("f",text(source,bare.aliasDeclarator().orElseThrow()));
                assertTrue(bare.bodyOptional().isEmpty());
                assertTrue(bare.parameters().isEmpty());
                assertSame(type(graph,alias),graph.functionType(bare).orElseThrow());
                assertSame(type(graph,alias),graph.functionType(defined).orElseThrow());
                assertTrue(defined.bodyOptional().isPresent());
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(n -> n.name().equals("f")).findFirst().orElseThrow();
                assertEquals("f(2)",text(source,call));
                assertEquals(occurrences,graph.callLookup(call).orElseThrow().candidates());
                assertEquals(List.of(defined),targets(graph,call,Relation.CALLS));
                assertSame(type(graph,defined),type(graph,call));
                assertEquals(ComputedType.Kind.INT,type(graph,function(graph,"main")).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    private static Identifier baseName(final Graph graph, final Declarator node) {
        return assertInstanceOf(Declaration.class,graph.parent(node).orElseThrow()).typeIdentifier().orElseThrow();
    }
}
