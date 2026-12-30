/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.object;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppFunctionAddressTest {
    @Test
    void exactIssueAddressRefersToFunctionAndHasCanonicalPointerType() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/function-address.cpp"));
        assertEquals("int f(int x); int (*fp)(int) = &f; int *g(int);\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var f = function(graph, "f");
                final var fp = object(graph, "fp");
                final var g = function(graph, "g");
                final var address = assertInstanceOf(AddressOf.class, fp.initializer().orElseThrow());
                final var operand = assertInstanceOf(Variable.class, address.operand());
                assertEquals("f", text(source, operand));
                assertEquals("&f", text(source, address));
                assertEquals(List.of(f), targets(graph, operand, Relation.REFERS_TO));
                final var signature = graph.functionType(f).orElseThrow();
                assertSame(signature, type(graph, operand));
                final var pointer = type(graph, address);
                assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                assertSame(pointer, type(graph, fp));
                assertSame(signature, element(graph, pointer));
                assertSame(type(graph, f), graph.functionSignature(signature).orElseThrow().result());
                assertEquals(ComputedType.Kind.POINTER, type(graph, g).kind());
                assertSame(type(graph, g), graph.functionSignature(graph.functionType(g).orElseThrow()).orElseThrow().result());
                assertTrue(targets(graph, fp, Relation.HAS_CONVERSION).isEmpty());
                assertTrue(graph.incoming(operand, Relation.DFG_READ).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void groupedAddressOtherPointersAndDirectCallRemainDistinctFromIndirectSyntax() throws Exception {
        final String source = "int f(int x){return x;} int zero(){return 0;} int i; int *p=&i; "
            + "int (*fp)(int)=(&f); int (*grouped)(int)=&(f); int (*arr[2])(int); int (*z)()=&zero; int (*const cv)(int)=&f; "
            + "int (*copy)(int)=f; int run(){int (*local)(int)=&f; local; local(1); (*local)(1); return f(1);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var f = function(graph, "f");
                final var pointer = type(graph, object(graph, "fp"));
                final var group = assertInstanceOf(Grouping.class, object(graph, "fp").initializer().orElseThrow());
                assertSame(pointer, type(graph, group));
                assertSame(pointer, type(graph, group.expression()));
                final var grouped = assertInstanceOf(AddressOf.class, object(graph, "grouped").initializer().orElseThrow());
                assertSame(pointer, type(graph, grouped));
                final var groupedOperand = assertInstanceOf(Grouping.class, grouped.operand());
                assertSame(graph.functionType(f).orElseThrow(), type(graph, groupedOperand));
                assertSame(graph.functionType(f).orElseThrow(), element(graph, pointer));
                final var arr = type(graph, object(graph, "arr"));
                assertEquals(BigInteger.TWO, arr.arrayBound().orElseThrow());
                assertSame(pointer, element(graph, arr));
                final var zeroPointer = type(graph, object(graph, "z"));
                assertSame(graph.functionType(function(graph, "zero")).orElseThrow(), element(graph, zeroPointer));
                assertEquals(List.of(), graph.functionSignature(element(graph, zeroPointer)).orElseThrow().parameters());
                assertSame(zeroPointer, type(graph, object(graph, "z").initializer().orElseThrow()));
                final var cv = type(graph, object(graph, "cv"));
                assertEquals(CvQualifiers.CONST, cv.qualifiers());
                assertSame(pointer, target(graph, cv, Relation.TYPE_UNQUALIFIED));
                assertSame(pointer, type(graph, object(graph, "cv").initializer().orElseThrow()));
                final var objectPointer = type(graph, object(graph, "p"));
                assertSame(type(graph, object(graph, "i")), element(graph, objectPointer));
                assertSame(objectPointer, type(graph, object(graph, "p").initializer().orElseThrow()));
                final var bare = object(graph, "copy").initializer().orElseThrow();
                assertEquals(List.of(f), targets(graph, bare, Relation.REFERS_TO));
                assertTrue(targets(graph, bare, Relation.HAS_TYPE).isEmpty()); // No implicit decay.
                final var local = object(graph, "local");
                final var run = function(graph, "run");
                final var read = assertInstanceOf(ExpressionStatement.class, run.body().statements().get(1)).expression().orElseThrow();
                assertEquals(Set.of(local), graph.incoming(read, Relation.DFG_READ));
                assertEquals(Set.of(local.initializer().orElseThrow()), graph.incoming(local, Relation.DFG_INITIALIZES));
                final var indirect = assertInstanceOf(NamedCall.class, assertInstanceOf(ExpressionStatement.class, run.body().statements().get(2)).expression().orElseThrow());
                assertEquals("local", indirect.name());
                final var expressionCall = assertInstanceOf(ExpressionCall.class, assertInstanceOf(ExpressionStatement.class, run.body().statements().get(3)).expression().orElseThrow());
                assertTrue(targets(graph, indirect, Relation.CALLS).isEmpty());
                assertEquals(List.of(local), targets(graph, indirect, Relation.REFERS_TO));
                assertSame(type(graph, f), type(graph, indirect));
                assertTrue(targets(graph, expressionCall, Relation.CALLS).isEmpty());
                assertSame(type(graph, f), type(graph, expressionCall));
                final var direct = assertInstanceOf(NamedCall.class, CppFunctionTypeTest.returned(run));
                assertEquals(List.of(f), targets(graph, direct, Relation.CALLS));
                assertSame(type(graph, f), type(graph, direct));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void fixedMismatchHasPreciseDiagnosticsButUnknownAndAmbiguousAreNotMismatch() throws Exception {
        final String source = "int fi(int); double fd(int); int z(); int f2(int,double); int withPtr(const int *); "
            + "int (*badResult)(int)=&fd; int (*badArity)(int)=&z; int (*badOrder)(double,int)=&f2; "
            + "int (*badPointee)(int*)=&withPtr; int value; int (*badObject)(int)=&value; "
            + "int *badFunction=&fi; void *badVoid=&fi; "
            + "int mystery(Unknown); int (*unknownSource)(int)=&mystery; int (*unknownTarget)(Unknown)=&fi; "
            + "int (*later)(int)=&notYet; int notYet(int); "
            + "int same(int); int same(int x){return x;} int (*repeat)(int)=&same; "
            + "int overloaded(int); int overloaded(double); int (*over)(int)=&overloaded; "
            + "extern int (&ref)(int); int (*fromRef)(int)=&ref; int (*next)(int)=&fi;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(7, diagnostics.size());
                assertTrue(diagnostics.stream().allMatch(n -> n.code().equals("type.invalidAddressConversion")
                    && n.parameters().equals(List.of("DIFFERENT_POINTEE"))));
                assertEquals(List.of("&fd", "&z", "&f2", "&withPtr", "&value", "&fi", "&fi"),
                    diagnostics.stream().map(n -> text(source, n)).toList());
                for (final String name : List.of("badResult","badArity","badOrder","badPointee","badObject","badFunction","badVoid")) {
                    final var decl = object(graph, name);
                    assertNotSame(type(graph, decl), type(graph, decl.initializer().orElseThrow()));
                    assertTrue(targets(graph, decl, Relation.HAS_CONVERSION).isEmpty());
                }
                final var same = ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals("same")).toList();
                assertEquals(2, same.size());
                assertNotSame(same.getFirst(), same.getLast());
                assertSame(graph.functionType(same.getFirst()).orElseThrow(), graph.functionType(same.getLast()).orElseThrow());
                for (final String name : List.of("unknownSource","later","repeat","over","fromRef")) {
                    final var address = assertInstanceOf(AddressOf.class, object(graph,name).initializer().orElseThrow());
                    assertTrue(targets(graph, address, Relation.HAS_TYPE).isEmpty(), name);
                    if (List.of("later","repeat","over").contains(name)) {
                        assertTrue(targets(graph, address.operand(), Relation.REFERS_TO).isEmpty(), name);
                    }
                }
                assertTrue(targets(graph, object(graph, "unknownTarget"), Relation.HAS_TYPE).isEmpty());
                final var next = object(graph, "next");
                assertSame(type(graph, next), type(graph, next.initializer().orElseThrow()));
            }
        }
    }

    @Test
    void nestedSignatureAndNamedClassMismatchesUseProvedComponents() throws Exception {
        final String source = "class A{}; class B{}; int classFn(A); int matrixFn(int (*p)[3]); "
            + "int nestFn(int (*p)(int)); int (*badClass)(B)=&classFn; "
            + "int (*badBound)(int (*)[4])=&matrixFn; int (*badNested)(int (*)(double))=&nestFn;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(List.of("&classFn", "&matrixFn", "&nestFn"), diagnostics.stream().map(n -> text(source, n)).toList());
                assertTrue(diagnostics.stream().allMatch(n -> n.code().equals("type.invalidAddressConversion")
                    && n.parameters().equals(List.of("DIFFERENT_POINTEE"))));
                for (final String name : List.of("badClass","badBound","badNested")) {
                    final var declarator = object(graph, name);
                    assertNotSame(type(graph, declarator), type(graph, declarator.initializer().orElseThrow()));
                    assertTrue(targets(graph, declarator, Relation.HAS_CONVERSION).isEmpty());
                }
            }
        }
    }

    @Test
    void localPointerDefinitionsRequireProvedInitializationAndDoNotSurviveAnUnprovedWrite() throws Exception {
        final String source = "int f(int); int wrong(double); int run(){"
            + "int (*good)(int)=&f; good; int (*bad)(int)=&wrong; bad; typedef int (*P)(int); "
            + "P alias=&f; alias; P unresolved=&missing; unresolved; good=&wrong; good; return 0;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var body = function(graph, "run").body().statements();
                final var good = object(graph, "good");
                final var bad = object(graph, "bad");
                final var alias = object(graph, "alias");
                final var unresolved = object(graph, "unresolved");
                assertEquals(Set.of(good.initializer().orElseThrow()), graph.incoming(good, Relation.DFG_INITIALIZES));
                assertEquals(Set.of(alias.initializer().orElseThrow()), graph.incoming(alias, Relation.DFG_INITIALIZES));
                assertTrue(graph.incoming(bad, Relation.DFG_INITIALIZES).isEmpty());
                assertTrue(graph.incoming(unresolved, Relation.DFG_INITIALIZES).isEmpty());
                assertEquals(Set.of(good), graph.incoming(read(body.get(1)), Relation.DFG_READ));
                assertTrue(graph.incoming(read(body.get(3)), Relation.DFG_READ).isEmpty());
                assertEquals(Set.of(alias), graph.incoming(read(body.get(6)), Relation.DFG_READ));
                assertTrue(graph.incoming(read(body.get(8)), Relation.DFG_READ).isEmpty());
                final var write = assertInstanceOf(Assignment.class, read(body.get(9)));
                assertTrue(graph.incoming(write, Relation.DFG_WRITE).isEmpty());
                assertTrue(graph.incoming(read(body.get(10)), Relation.DFG_READ).isEmpty());
                assertEquals(List.of("&wrong","&wrong"), DiagnosticCollector.collect(graph).stream().map(n -> text(source,n)).toList());
            }
        }
    }

    @Test
    void localPrototypeAndShadowedObjectRemainDifferentAndMemberAddressIsDeferred() throws Exception {
        final String source = "int glob(int); int run(){int local(int); int (*ok)(int)=&local; "
            + "int glob; int *p=&glob; int (*bad)(int)=&glob; return 0;} "
            + "class C{int method(int); int m(){int (*member)(int)=&method;return 0;}};";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var ok = object(graph, "ok");
                final var address = assertInstanceOf(AddressOf.class, ok.initializer().orElseThrow());
                final var local = assertInstanceOf(Function.class, function(graph, "run").body().statements().getFirst());
                assertEquals(List.of(local), targets(graph,address.operand(),Relation.REFERS_TO));
                assertSame(graph.functionType(local).orElseThrow(), element(graph, type(graph,address)));
                final var p = object(graph, "p");
                final var addressed = assertInstanceOf(AddressOf.class, p.initializer().orElseThrow());
                assertEquals(List.of(object(graph,"glob")), targets(graph,addressed.operand(),Relation.REFERS_TO));
                assertSame(type(graph, p), type(graph, addressed));
                final var member = assertInstanceOf(AddressOf.class, object(graph, "member").initializer().orElseThrow());
                assertTrue(targets(graph, member, Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, member.operand(), Relation.HAS_TYPE).isEmpty());
                assertEquals(List.of("&glob"), DiagnosticCollector.collect(graph).stream().map(n -> text(source,n)).toList());
            }
        }
    }

    private static Expression read(final Statement statement) {
        return assertInstanceOf(ExpressionStatement.class, statement).expression().orElseThrow();
    }
}
