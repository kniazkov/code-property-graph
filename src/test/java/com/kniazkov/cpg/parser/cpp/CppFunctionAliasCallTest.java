/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppFunctionAliasCallTest {

    @Test
    void exactParentAndChildInputsHaveOneCanonicalFunctionPointerAndDirectCall() throws Exception {
        final String parent = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/function-alias-address.cpp"));
        final String child = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/function-alias-call.cpp"));
        assertEquals("typedef int F(int); F f; F *p = &f;\n",parent);
        assertEquals("typedef int F(int); F f; F *p = &f; int use(){ return f(1); }\n",child);
        try (var parser = new Parser(Language.CPP03)) {
            for (final String source : List.of(parent,child)) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var alias = object(graph,"F");
                    final var f = function(graph,"f");
                    assertEquals("F f;",text(source,f));
                    assertEquals("F",text(source,f.typeIdentifier().orElseThrow()));
                    assertEquals(List.of(alias),targets(graph,f.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                    assertEquals("f",text(source,f.aliasDeclarator().orElseThrow()));
                    assertSame(f,graph.parent(f.aliasDeclarator().orElseThrow()).orElseThrow());
                    assertEquals(DeclarationKind.DECLARATION_ONLY,graph.declarationKind(f).orElseThrow());
                    assertTrue(f.bodyOptional().isEmpty() && f.parameters().isEmpty() && f.suffix().isEmpty());
                    assertNull(f.returnTypeName());
                    final var signature = graph.functionSignature(type(graph,alias)).orElseThrow();
                    assertEquals(ComputedType.Kind.INT,signature.result().kind());
                    assertEquals(List.of(signature.result()),signature.parameters());
                    assertSame(type(graph,alias),graph.functionType(f).orElseThrow());
                    assertSame(signature.result(),type(graph,f));
                    final var p = object(graph,"p");
                    final var pointer = type(graph,p);
                    assertEquals(ComputedType.Kind.POINTER,pointer.kind());
                    assertSame(type(graph,alias),element(graph,pointer));
                    final var address = assertInstanceOf(AddressOf.class,p.initializer().orElseThrow());
                    assertEquals("&f",text(source,address));
                    assertEquals("f",text(source,address.operand()));
                    assertEquals(List.of(f),targets(graph,address.operand(),Relation.REFERS_TO));
                    assertSame(type(graph,alias),type(graph,address.operand()));
                    assertSame(pointer,type(graph,address));
                    assertTrue(targets(graph,address,Relation.CALLS).isEmpty());
                    if (source.equals(child)) {
                        final var call = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"use")));
                        assertEquals("f(1)",text(source,call));
                        assertEquals(1,call.arguments().size());
                        assertSame(signature.parameters().getFirst(),type(graph,call.arguments().getFirst()));
                        assertEquals(List.of(f),targets(graph,call,Relation.CALLS));
                        assertSame(signature.result(),type(graph,call));
                        // The declaration has no body or actual parameter
                        // nodes, so no fictitious interprocedural flow exists.
                        assertTrue(graph.nodes().stream().allMatch(node -> targets(graph,node,Relation.DFG_ARGUMENT).isEmpty()));
                        assertTrue(targets(graph,f,Relation.HAS_ENTRY).isEmpty());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void computedSlotsNotWrittenSyntaxDetermineArityAndExactTypes() throws Exception {
        final String source = "typedef int F(int); typedef F G; G f; typedef int Z(); Z zero; "
            + "typedef int Ordered(int,double,int); Ordered ordered; typedef int Ptr(int*); Ptr ptr; "
            + "typedef int Ref(int&); Ref ref; int value; "
            + "void run(){ f(1); f(); f(1.0); f(1,2); zero(); zero(1); "
            + "ordered(1,2.0,3); ordered(1,2,3.0); ptr(&value); ref(value); f(missing); }";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var f = function(graph,"f");
                assertSame(type(graph,object(graph,"F")),graph.functionType(f).orElseThrow());
                assertSame(type(graph,object(graph,"G")),graph.functionType(f).orElseThrow());
                assertTrue(f.parameters().isEmpty());
                final var ordered = function(graph,"ordered");
                final var signature = graph.functionSignature(graph.functionType(ordered).orElseThrow()).orElseThrow();
                assertEquals(List.of(ComputedType.Kind.INT,ComputedType.Kind.DOUBLE,ComputedType.Kind.INT),
                    signature.parameters().stream().map(ComputedType::kind).toList());
                assertSame(signature.parameters().getFirst(),signature.parameters().getLast());
                for (final var call : calls(graph)) {
                    final String written = text(source,call);
                    final boolean exact = List.of("f(1)","zero()","ordered(1,2.0,3)","ptr(&value)").contains(written);
                    if (exact) {
                        final var target = function(graph,call.name());
                        assertEquals(List.of(target),targets(graph,call,Relation.CALLS),written);
                        assertSame(type(graph,target),type(graph,call));
                    } else {
                        assertTrue(targets(graph,call,Relation.CALLS).isEmpty(),written);
                        assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty(),written);
                    }
                }
                assertEquals(11,calls(graph).size());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void duplicateDeclarationsAndDefinitionRetainSyntaxButSelectVisibleEntity() throws Exception {
        final String source = "typedef int F(int); F f; int f(int x){return x;} F again; F again; "
            + "F *p=&f; F *q=&again; F solo; F *good=&(solo); F &r=*good; "
            + "F *implicit=solo; int run(){ f(1); again(1); solo(1); good(1); (*good)(1); return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var callable = type(graph,object(graph,"F"));
                for (final String name : List.of("f","again")) {
                    final var occurrences = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                        .filter(fn -> fn.name().equals(name)).toList();
                    assertEquals(2,occurrences.size());
                    assertNotSame(occurrences.getFirst(),occurrences.getLast());
                    for (final var occurrence : occurrences) assertSame(callable,graph.functionType(occurrence).orElseThrow());
                }
                for (final String name : List.of("p","q")) {
                    final var address = assertInstanceOf(AddressOf.class,object(graph,name).initializer().orElseThrow());
                    assertTrue(targets(graph,address,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph,address.operand(),Relation.REFERS_TO).isEmpty());
                }
                final var good = object(graph,"good");
                final var pointer = type(graph,good);
                assertSame(callable,element(graph,pointer));
                final var address = assertInstanceOf(AddressOf.class,good.initializer().orElseThrow());
                assertSame(pointer,type(graph,address));
                final var ref = type(graph,object(graph,"r"));
                assertEquals(ComputedType.Kind.REFERENCE,ref.kind());
                assertSame(callable,element(graph,ref));
                assertTrue(targets(graph,object(graph,"implicit").initializer().orElseThrow(),Relation.HAS_TYPE).isEmpty());
                for (final var call : calls(graph)) {
                    final var matching = ((TranslationUnit)graph.root()).functions().stream()
                        .filter(fn -> fn.name().equals(call.name())).toList();
                    final var expected = switch (call.name()) {
                        case "f" -> List.of(matching.getLast());
                        case "again", "solo" -> List.of(matching.getFirst());
                        default -> List.<Function>of();
                    };
                    assertEquals(expected,targets(graph,call,Relation.CALLS),call.name());
                    if (!expected.isEmpty()) {
                        assertEquals(matching,graph.callLookup(call).orElseThrow().candidates());
                        assertSame(type(graph,expected.getFirst()),type(graph,call));
                    } else if (call.name().equals("good")) {
                        assertEquals(List.of(good),targets(graph,call,Relation.REFERS_TO));
                        assertSame(type(graph,function(graph,"solo")),type(graph,call));
                    } else {
                        assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                    }
                }
                final var indirect = graph.treeNodes().stream().filter(ExpressionCall.class::isInstance).toList();
                assertEquals(1,indirect.size());
                assertTrue(targets(graph,indirect.getFirst(),Relation.CALLS).isEmpty());
                assertSame(type(graph,function(graph,"solo")),type(graph,indirect.getFirst()));
            }
        }
    }

    @Test
    void memberVisibilityLocalShadowAndUnevaluatedCallKeepExistingBoundaries() throws Exception {
        final String source = "typedef int F(int); class C { F hidden; public: F method; }; "
            + "F outer; void run(){C c; c.method(1); c.hidden(1); {int outer; outer(1);} "
            + "{F local; F *p=&local; local(1);} sizeof(outer(1)); }";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var members = graph.treeNodes().stream().filter(MemberCall.class::isInstance).map(MemberCall.class::cast).toList();
                assertEquals(2,members.size());
                for (final var call : members) assertEquals(call.name().equals("method") ? List.of(function(graph,"method")) : List.of(),
                    targets(graph,call,Relation.CALLS));
                final var local = function(graph,"local");
                final var p = object(graph,"p");
                assertEquals(List.of(local),targets(graph,((AddressOf)p.initializer().orElseThrow()).operand(),Relation.REFERS_TO));
                assertSame(type(graph,p),type(graph,p.initializer().orElseThrow()));
                final var named = calls(graph);
                assertEquals(3,named.size());
                for (final var call : named) {
                    assertEquals(call.name().equals("local") ? List.of(local) : List.of(),targets(graph,call,Relation.CALLS));
                }
                final var unevaluated = named.stream().filter(call -> insideSizeof(graph,call)).toList();
                assertEquals(1,unevaluated.size());
                assertEquals("outer(1)",text(source,unevaluated.getFirst()));
                assertSame(type(graph,function(graph,"outer")),type(graph,unevaluated.getFirst()));
            }
        }
    }

    @Test
    void selectiveAnalysisDoesNotPublishUnrequestedCallsOrTypeFacts() throws Exception {
        final String source = "typedef int F(int); F f; F *p=&f; int use(){return f(1);}";
        try (var refs = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build());
             var types = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build());
             var calls = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALLS).build())) {
            final var onlyRefs = refs.parse(source);
            final var f = function(onlyRefs,"f");
            assertTrue(f.aliasDeclarator().isPresent());
            assertEquals(List.of(object(onlyRefs,"F")),targets(onlyRefs,f.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertTrue(onlyRefs.treeNodes().stream().allMatch(node -> targets(onlyRefs,node,Relation.HAS_TYPE).isEmpty()));
            assertTrue(onlyRefs.treeNodes().stream().allMatch(node -> targets(onlyRefs,node,Relation.CALLS).isEmpty()));
            final var onlyTypes = types.parse(source);
            assertSame(type(onlyTypes,object(onlyTypes,"p")),type(onlyTypes,object(onlyTypes,"p").initializer().orElseThrow()));
            assertTrue(calls(onlyTypes).stream().allMatch(call -> targets(onlyTypes,call,Relation.CALLS).isEmpty()));
            final var onlyCalls = calls.parse(source);
            assertEquals(List.of(function(onlyCalls,"f")),targets(onlyCalls,calls(onlyCalls).getFirst(),Relation.CALLS));
        }
    }

    @Test
    void incompatibleFunctionPointerInitializerKeepsActualAddressAndReportsOnlyProvedMismatch() throws Exception {
        final String source = "typedef int F(int); typedef int G(double); F f; G g; F *good=&f; F *bad=&g; "
            + "F *unknown=&missing; int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var good = object(graph,"good");
                assertSame(type(graph,good),type(graph,good.initializer().orElseThrow()));
                final var bad = object(graph,"bad");
                final var address = assertInstanceOf(AddressOf.class,bad.initializer().orElseThrow());
                assertSame(graph.functionType(function(graph,"g")).orElseThrow(),element(graph,type(graph,address)));
                assertNotSame(type(graph,bad),type(graph,address));
                assertTrue(targets(graph,object(graph,"unknown").initializer().orElseThrow(),Relation.HAS_TYPE).isEmpty());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidAddressConversion"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("&g"),errors.stream().map(e -> text(source,e)).toList());
                assertEquals("int tail();",text(source,function(graph,"tail")));
            }
        }
    }

    private static boolean insideSizeof(final Graph graph, final Node node) {
        for (Node parent = graph.parent(node).orElse(null); parent != null; parent = graph.parent(parent).orElse(null)) {
            if (parent instanceof Sizeof) return true;
        }
        return false;
    }

    private static Function function(final Graph graph, final String name) {
        final var found = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(fn -> fn.name().equals(name)).toList();
        assertEquals(1,found.size(),name);
        return found.getFirst();
    }

    private static List<NamedCall> calls(final Graph graph) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
    }
}
