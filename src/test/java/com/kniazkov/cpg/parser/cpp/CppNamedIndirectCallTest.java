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
import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppNamedIndirectCallTest {
    static final String SCOPE = "typedef int (*Callback)(int); int f(int); int f(int x){return x;} "
        + "Callback global; int before(){return late(1);} Callback late; int after(){return late(1);} "
        + "int apply(Callback p,int x); int apply(Callback p,int x){return p(x);} "
        + "int use(){return global(1);} int direct(){return f(1);} "
        + "int shadow(Callback f){return f(1);} int nested(){Callback f;return f(1);} "
        + "int (*array[2])(int); int indexed(){return array[0](1);}";
    static final String BOUNDARIES = "int f(int); extern int (*repeat)(int); extern int (*repeat)(int); "
        + "int ambiguous(){return repeat(1);} int hiding(){T * f;return f(1);} "
        + "int conflict(int (*f)(int)){int f;return f(1);} typedef int Alias; int cast(){return Alias(1);} "
        + "class C {public:int (*member)(int);int method(){return member(1);}}; "
        + "C object; int callable(){return object(1);} Missing unknown; int use(){return unknown(1);} "
        + "int missing(){return absent(1);} int ok(int (*p)(int)){return p(1);}";
    static final String INVALID = "int bad(int (*p)(int),int x){p();p(x,x);x(x);return p(x);} "
        + "int arg(int (*p)(int *),int *x){p(1.0);return p(x);} "
        + "int pointerArg(int (*p)(int),int *x){p(x);return p(1);}";
    static final String CONVERSIONS = "int numeric(int (*p)(double)){return p(1);} "
        + "int nullPointer(int (*p)(int *)){return p(0);} "
        + "int pointerBool(int (*p)(bool),int *x){return p(x);} "
        + "int unknown(int (*p)(int)){return p(missing);} int ok(int (*p)(int)){return p(1);}";

    @Test
    void exactNamedCallSeparatesReferenceLookupAndTypeProducts() throws Exception {
        final var file = Path.of("src/test/resources/fixtures/cpp/03/functions/named-indirect-call.cpp");
        final var source = Files.readString(file);
        assertEquals("int apply(int (*p)(int), int x) { return p(x); }\n",source);
        for (final var selected : List.of(List.of(AnalysisResult.REFERS_TO),List.of(AnalysisResult.CALL_LOOKUP),
            List.of(AnalysisResult.HAS_TYPE),List.of(AnalysisResult.CALLS),List.<AnalysisResult>of())) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) config.analysis(selected.toArray(AnalysisResult[]::new));
            try (var parser = new Parser(config.build())) {
                final var raw = parser.parse(new StringSource(file.toString(),source));
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var apply = function(graph,"apply");
                    final var call = named(graph,"apply");
                    final var argument = assertInstanceOf(Variable.class,call.arguments().getFirst());
                    assertEquals("p(x)",text(source,call));
                    assertEquals("x",text(source,argument));
                    assertEquals(file.toString(),call.fragment().orElseThrow().source().name());
                    if (selected.equals(List.of(AnalysisResult.CALL_LOOKUP))) {
                        assertTrue(targets(graph,call,Relation.REFERS_TO).isEmpty());
                        assertTrue(targets(graph,argument,Relation.REFERS_TO).isEmpty());
                    } else {
                        assertEquals(List.of(apply.parameters().getFirst()),targets(graph,call,Relation.REFERS_TO));
                        assertEquals(List.of(apply.parameters().getLast()),targets(graph,argument,Relation.REFERS_TO));
                    }
                    if (selected.equals(List.of(AnalysisResult.REFERS_TO)) || selected.equals(List.of(AnalysisResult.HAS_TYPE))) {
                        assertFalse(graph.hasCallLookupFacts(call));
                    } else {
                        final var lookup = graph.callLookup(call).orElseThrow();
                        assertEquals(CallLookupResult.Status.HIDDEN,lookup.status());
                        assertTrue(lookup.candidates().isEmpty());
                        assertTrue(graph.incoming(apply.parameters().getFirst(),Relation.DECLARES).contains(lookup.scope().orElseThrow()));
                    }
                    if (selected.equals(List.of(AnalysisResult.REFERS_TO)) || selected.equals(List.of(AnalysisResult.CALL_LOOKUP))) {
                        assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                    } else {
                        final var pointer = type(graph,apply.parameters().getFirst());
                        final var signature = graph.functionSignature(element(graph,pointer)).orElseThrow();
                        assertEquals(List.of(type(graph,argument)),signature.parameters());
                        assertSame(signature.result(),type(graph,call));
                    }
                    noTarget(graph,call);
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void ordinaryShadowingAndPrototypeDefinitionDoNotChangeDirectLookup() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(SCOPE);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                final var apply = unit.functions().stream().filter(fn -> fn.name().equals("apply")).toList();
                assertEquals(2,apply.size());
                assertSame(graph.functionType(apply.getFirst()).orElseThrow(),graph.functionType(apply.getLast()).orElseThrow());
                final var p = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(apply.getLast()));
                assertEquals(List.of(apply.getLast().parameters().getFirst()),targets(graph,p,Relation.REFERS_TO));
                for (final var name : List.of("global","late")) {
                    final var call = named(graph,name.equals("global") ? "use" : "after");
                    assertEquals(List.of(CppSameUnqualifiedNameStatementTest.objects(graph,name).getFirst()),targets(graph,call,Relation.REFERS_TO));
                    assertEquals(ComputedType.Kind.INT,type(graph,call).kind());
                    noTarget(graph,call);
                }
                for (final var name : List.of("shadow","nested")) {
                    final var call = named(graph,name);
                    assertEquals(CallLookupResult.Status.HIDDEN,graph.callLookup(call).orElseThrow().status());
                    assertEquals(1,targets(graph,call,Relation.REFERS_TO).size());
                    assertFalse(targets(graph,call,Relation.REFERS_TO).getFirst() instanceof Function);
                    assertEquals(ComputedType.Kind.INT,type(graph,call).kind());
                    noTarget(graph,call);
                }
                final var before = named(graph,"before");
                assertEquals(CallLookupResult.Status.NOT_FOUND,graph.callLookup(before).orElseThrow().status());
                assertTrue(targets(graph,before,Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph,before,Relation.HAS_TYPE).isEmpty());
                final var direct = named(graph,"direct");
                final var functions = unit.functions().stream().filter(fn -> fn.name().equals("f")).toList();
                assertEquals(functions,graph.callLookup(direct).orElseThrow().candidates());
                assertEquals(List.of(functions.getLast()),targets(graph,direct,Relation.CALLS));
                assertTrue(targets(graph,direct,Relation.REFERS_TO).isEmpty());
                final var indexed = assertInstanceOf(ExpressionCall.class,CppFunctionTypeTest.returned(function(graph,"indexed")));
                assertSame(type(graph,direct),type(graph,indexed));
                assertTrue(targets(graph,indexed,Relation.CALLS).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void unstableOrUnsupportedBindingsCannotExposeAnOuterFunctionOrChooseAnObject() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(BOUNDARIES);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final var owner : List.of("ambiguous","hiding","conflict","cast","missing")) {
                    final var call = named(graph,owner);
                    assertTrue(targets(graph,call,Relation.REFERS_TO).isEmpty(),owner);
                    assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty(),owner);
                    noTarget(graph,call);
                }
                final var member = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(call -> call.name().equals("member")).findFirst().orElseThrow();
                assertTrue(targets(graph,member,Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph,member,Relation.HAS_TYPE).isEmpty());
                noTarget(graph,member);
                for (final var owner : List.of("callable","use")) {
                    final var call = named(graph,owner);
                    // The object name is proved, not its ability to be called.
                    assertEquals(1,targets(graph,call,Relation.REFERS_TO).size(),owner);
                    assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty(),owner);
                    noTarget(graph,call);
                }
                assertEquals(ComputedType.Kind.INT,type(graph,named(graph,"ok")).kind());
            }
        }
    }

    @Test
    void invalidNamedCallReportsArityOperandArgumentAndContinues() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(INVALID);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidCallArity","type.invalidCallArity","type.nonCallableExpression",
                    "type.incompatibleCallArgument","type.incompatibleCallArgument"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("p()","p(x,x)","x(x)","1.0","x"),errors.stream().map(item -> text(INVALID,item)).toList());
                assertEquals(List.of(List.of("1","0"),List.of("1","2"),List.of("INT"),
                    List.of("1","POINTER","DOUBLE"),List.of("1","INT","POINTER")),errors.stream().map(Diagnostic::parameters).toList());
                final var good = List.of(named(graph,"bad"),named(graph,"arg"),named(graph,"pointerArg"));
                final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
                for (final var call : calls) {
                    assertEquals(1,targets(graph,call,Relation.REFERS_TO).size());
                    noTarget(graph,call);
                    if (good.contains(call)) assertEquals(ComputedType.Kind.INT,type(graph,call).kind());
                    else assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                }
            }
        }
    }

    @Test
    void conversionsUnknownAndDiagnosticsOffRemainConservative() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(CONVERSIONS);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final var owner : List.of("numeric","nullPointer","pointerBool","unknown")) {
                    final var call = named(graph,owner);
                    assertEquals(1,targets(graph,call,Relation.REFERS_TO).size());
                    assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                    noTarget(graph,call);
                }
                assertEquals(ComputedType.Kind.INT,type(graph,named(graph,"ok")).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build())) {
            final var graph = parser.parse(INVALID);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var bad = graph.treeNodes().stream().filter(NamedCall.class::isInstance)
                .filter(node -> text(INVALID,node).equals("p()")).findFirst().orElseThrow();
            assertTrue(targets(graph,bad,Relation.HAS_TYPE).isEmpty());
            assertEquals(ComputedType.Kind.INT,type(graph,named(graph,"bad")).kind());
        }
    }

    private static NamedCall named(final Graph graph, final String owner) {
        return assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,owner)));
    }

    private static void noTarget(final Graph graph, final NamedCall call) {
        assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
        assertTrue(call.arguments().stream().allMatch(arg -> targets(graph,arg,Relation.DFG_ARGUMENT).isEmpty()));
        assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
    }
}
