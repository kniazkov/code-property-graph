/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppArrayParameterRestrictionsTest {
    @Test
    void issueFixtureDistinguishesAdjustmentFromForbiddenImmediateReferent() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/array-parameter-restrictions.cpp"));
        assertEquals("void ok(int a[]); void bad(int (*p)[]); void ref(int (&r)[]); void known(int (&r)[3]); int tail();\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var ok = function(graph, "ok");
                final var p = ok.parameters().getFirst();
                final var written = graph.parameterWrittenType(p).orElseThrow();
                assertEquals(ComputedType.Kind.ARRAY, written.kind());
                assertTrue(written.arrayBound().isEmpty());
                assertEquals(ComputedType.Kind.POINTER, type(graph,p).kind());
                assertSame(element(graph,written),element(graph,type(graph,p)));
                assertEquals(List.of(type(graph,p)),CppFunctionTypeTest.signature(graph,ok).parameters());
                assertInvalid(graph,"bad", "int (*p)[]", source);
                assertInvalid(graph,"ref", "int (&r)[]", source);
                final var known = function(graph,"known");
                final var ref = type(graph,known.parameters().getFirst());
                assertEquals(ComputedType.Kind.REFERENCE,ref.kind());
                final var array = element(graph,ref);
                assertEquals(ComputedType.Kind.ARRAY,array.kind());
                assertEquals(BigInteger.valueOf(3),array.arrayBound().orElseThrow());
                assertEquals(List.of(ref),CppFunctionTypeTest.signature(graph,known).parameters());
                assertSame(element(graph,array),type(graph,function(graph,"tail")));
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidArrayParameter","type.invalidArrayParameter"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(List.of("POINTER_TO_UNKNOWN_BOUND"),List.of("REFERENCE_TO_UNKNOWN_BOUND")),errors.stream().map(Diagnostic::parameters).toList());
                assertEquals(List.of("[]","[]"),errors.stream().map(n -> text(source,n)).toList());
            }
        }
    }

    @Test
    void aliasesAndKnownBoundsPreserveCanonicalIdentityAndUnknownExpressionsRemainUnknown() throws Exception {
        final String source = "typedef int A[]; typedef int B[3]; typedef int (&R)[]; typedef int (&S)[3]; "
            + "typedef int (*P)[]; void adj(A a); void plain(int *a); void bad(A *p); void badRef(A &r); "
            + "void badAlias(R r); void badPointer(P p); void good(B *p); void explicitPtr(int (*p)[3]); "
            + "void goodRef(B &r); void goodAlias(S r); void explicitRef(int (&r)[3]); "
            + "void deep(int (**p)[]); void deepAlias(P *p); void unknown(int (*p)[N]); "
            + "void unknownRef(int (&r)[N]); void matrix(int a[][3]); void end();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                for (final var names : List.of(List.of("adj","plain"),List.of("good","explicitPtr","matrix"),
                    List.of("goodRef","goodAlias","explicitRef"),List.of("deep","deepAlias"))) {
                    final var first = graph.functionType(function(graph,names.getFirst())).orElseThrow();
                    for (final var name : names) assertSame(first,graph.functionType(function(graph,name)).orElseThrow(),name);
                }
                final var deep = type(graph,function(graph,"deep").parameters().getFirst());
                assertEquals(ComputedType.Kind.POINTER,deep.kind());
                assertEquals(ComputedType.Kind.POINTER,element(graph,deep).kind());
                assertTrue(element(graph,element(graph,deep)).arrayBound().isEmpty());
                for (final var name : List.of("bad","badRef","badAlias","badPointer")) {
                    final var f = function(graph,name);
                    assertTrue(graph.property(f,Properties.INVALID_FUNCTION_TYPE).orElse(false),name);
                    assertTrue(graph.functionType(f).isEmpty(),name);
                    assertTrue(targets(graph,f.parameters().getFirst(),Relation.HAS_TYPE).isEmpty(),name);
                }
                for (final var name : List.of("unknown","unknownRef")) {
                    final var f = function(graph,name);
                    assertTrue(graph.property(f,Properties.INVALID_FUNCTION_TYPE).isEmpty(),name);
                    assertTrue(graph.functionType(f).isEmpty(),name);
                    assertTrue(targets(graph,f.parameters().getFirst(),Relation.HAS_TYPE).isEmpty(),name);
                }
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("A","A","R","P"),errors.stream().map(n -> text(source,n)).toList());
                assertTrue(errors.stream().allMatch(d -> d.code().equals("type.invalidArrayParameter")));
                assertTrue(graph.functionType(function(graph,"end")).isPresent());
            }
        }
    }

    @Test
    void normalizedDeclarationsAndCallsWithoutReferenceBindingOrInvalidDataFlow() throws Exception {
        final String source = "int same(int a[]); int same(int *a){return 0;} "
            + "int exact(int a[]){a;return 0;} int bad(int (*p)[]){p;return 0;} "
            + "int known(int (&r)[3]){r;return 0;} int nested(int (*cb)(int (*)[])); "
            + "int run(){int v;int *p=&v;int (*q)[];int a[3];same(p);bad(q);known(a);exact(a);return exact(p);}";
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                    final var same = ((TranslationUnit)graph.root()).functions().stream().filter(f -> f.name().equals("same")).toList();
                    assertEquals(2,same.size());
                    assertNotSame(same.getFirst(),same.getLast());
                    assertSame(graph.functionType(same.getFirst()).orElseThrow(),graph.functionType(same.getLast()).orElseThrow());
                    assertInvalid(graph,"bad","int (*p)[]",source);
                    final var nested = function(graph,"nested");
                    assertTrue(graph.property(nested,Properties.INVALID_FUNCTION_TYPE).orElse(false));
                    assertTrue(graph.functionType(nested).isEmpty());
                    for (final var name : List.of("bad","known")) {
                        final var body = function(graph,name);
                        final var read = ((ExpressionStatement)body.body().statements().getFirst()).expression().orElseThrow();
                        assertTrue(targets(graph,read,Relation.HAS_TYPE).isEmpty(),name);
                        assertTrue(graph.incoming(read,Relation.DFG_READ).isEmpty(),name);
                    }
                    final var run = function(graph,"run");
                    for (final var statement : run.body().statements()) {
                        if (statement instanceof ExpressionStatement item && item.expression().orElse(null) instanceof NamedCall call) {
                            if (call.name().equals("same")) {
                                assertEquals(same,graph.callLookup(call).orElseThrow().candidates());
                                assertEquals(List.of(same.getLast()),targets(graph,call,Relation.CALLS));
                                assertSame(type(graph,same.getLast()),type(graph,call));
                            } else {
                                assertTrue(targets(graph,call,Relation.CALLS).isEmpty(),call.name());
                                assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty(),call.name());
                            }
                        }
                    }
                    final var call = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(run));
                    final var exact = function(graph,"exact");
                    assertEquals(List.of(exact),targets(graph,call,Relation.CALLS));
                    assertSame(type(graph,exact),type(graph,call));
                    final var errors = DiagnosticCollector.collect(graph);
                    if (level == DiagnosticLevel.OFF) assertTrue(errors.isEmpty());
                    else assertEquals(List.of("[]","[]"),errors.stream().map(n -> text(source,n)).toList());
                }
            }
        }
    }

    private static void assertInvalid(final Graph graph, final String name, final String spelling, final String source) {
        final var f = function(graph,name);
        final var p = f.parameters().getFirst();
        assertEquals(spelling,text(source,p));
        assertTrue(graph.property(p,Properties.INVALID_FUNCTION_TYPE).orElse(false));
        assertTrue(graph.property(f,Properties.INVALID_FUNCTION_TYPE).orElse(false));
        assertTrue(targets(graph,p,Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(graph,p,Relation.HAS_WRITTEN_TYPE).isEmpty());
        assertTrue(targets(graph,f,Relation.HAS_FUNCTION_TYPE).isEmpty());
        assertTrue(graph.functionType(f).isEmpty());
        assertTrue(targets(graph,f,Relation.HAS_TYPE).size()==1); // Independently proved result, not a callable signature.
    }
}
