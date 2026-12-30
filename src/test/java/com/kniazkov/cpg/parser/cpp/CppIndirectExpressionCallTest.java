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
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppIndirectExpressionCallTest {
    static final String FORMS = "int apply(int (*p)(int), int x); "
        + "int apply(int (*p)(int), int x){return (*p)(x);} "
        + "int grouping(int (*p)(int), int x){return (p)(x);} "
        + "int (*slots[2])(int); int indexed(int i,int x){return slots[i](x);} "
        + "int named(int (*p)(int),int x){return p(x);} "
        + "double ordered(double (*p)(int,double),int a,double b){return (*p)(a,b);}";
    static final String INVALID = "int bad(int (*p)(int),int x){(*p)();(*p)(x,x);(x)(x);return (*p)(x);} "
        + "int arg(int (*p)(int *),int *x){(*p)(1.0);return (*p)(x);} "
        + "int pointerArg(int (*p)(int),int *x){(*p)(x);return (*p)(1);}";
    static final String BOUNDARIES = "int unknown(int (*p)(int)){return (*p)(missing);} "
        + "int numeric(int (*p)(double)){return (*p)(1);} "
        + "int nullPointer(int (*p)(int *)){return (*p)(0);} "
        + "int pointerBool(int (*p)(bool),int *x){return (*p)(x);} "
        + "int ref(int (*p)(int &),int x){return (*p)(x);} "
        + "int variadic(int (*p)(int,...)){return (*p)(1,2);} "
        + "class C {}; int classArg(int (*p)(C),C x){return (*p)(x);} "
        + "int trailing(int (*p)(int)){return (*p)(1);}";

    @Test
    void exactOriginalExpressionCallRetainsCalleeAndParameterAndTypesWithoutTarget() throws Exception {
        final var file = Path.of("src/test/resources/fixtures/cpp/03/functions/indirect-call.cpp");
        final String source = Files.readString(file);
        assertEquals("int apply(int (*p)(int), int x) { return (*p)(x); }\n",source);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALLS).build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(new StringSource(file.toString(),source));
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var apply = function(graph,"apply");
                    final var call = returned(graph,"apply");
                    final var group = assertInstanceOf(Grouping.class,call.callee());
                    final var deref = assertInstanceOf(Dereference.class,group.expression());
                    final var p = assertInstanceOf(Variable.class,deref.operand());
                    final var x = assertInstanceOf(Variable.class,call.arguments().getFirst());
                    assertEquals(List.of("(*p)(x)","(*p)","*p","p","x"),
                        List.of(call,group,deref,p,x).stream().map(item -> text(source,item)).toList());
                    assertEquals(file.toString(),call.fragment().orElseThrow().source().name());
                    assertEquals(List.of(apply.parameters().getFirst()),targets(graph,p,Relation.REFERS_TO));
                    assertEquals(List.of(apply.parameters().getLast()),targets(graph,x,Relation.REFERS_TO));
                    final var pointer = type(graph,apply.parameters().getFirst());
                    final var signature = graph.functionSignature(element(graph,pointer)).orElseThrow();
                    assertSame(pointer,type(graph,p));
                    assertSame(element(graph,pointer),type(graph,deref));
                    assertSame(type(graph,deref),type(graph,group));
                    assertEquals(List.of(type(graph,x)),signature.parameters());
                    assertEquals(ComputedType.Kind.INT,signature.result().kind());
                    assertSame(signature.result(),type(graph,call));
                    noTarget(graph,call);
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void prototypeDefinitionGroupedPointerArrayAndOrderedParametersShareProvedTypes() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(FORMS);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var apply = ((TranslationUnit)graph.root()).functions().stream().filter(n -> n.name().equals("apply")).toList();
                assertEquals(2,apply.size());
                assertSame(graph.functionType(apply.getFirst()).orElseThrow(),graph.functionType(apply.getLast()).orElseThrow());
                final var explicit = assertInstanceOf(ExpressionCall.class,CppFunctionTypeTest.returned(apply.getLast()));
                final var grouped = returned(graph,"grouping");
                final var i = returned(graph,"indexed");
                final var slot = assertInstanceOf(Subscript.class,i.callee());
                final var slots = CppSameUnqualifiedNameStatementTest.objects(graph,"slots").getFirst();
                assertEquals(List.of(slots),targets(graph,slot.left(),Relation.REFERS_TO));
                assertEquals(List.of(function(graph,"indexed").parameters().getFirst()),targets(graph,slot.right(),Relation.REFERS_TO));
                assertSame(element(graph,type(graph,slots)),type(graph,slot));
                assertSame(type(graph,slot),type(graph,grouped.callee()));
                for (final var call : List.of(explicit,grouped,i)) {
                    assertSame(type(graph,apply.getFirst()),type(graph,call));
                    noTarget(graph,call);
                }
                final var ordered = returned(graph,"ordered");
                final var orderedSignature = graph.functionSignature(type(graph,ordered.callee())).orElseThrow();
                assertEquals(List.of(ComputedType.Kind.INT,ComputedType.Kind.DOUBLE),orderedSignature.parameters().stream().map(ComputedType::kind).toList());
                assertEquals(orderedSignature.parameters(),ordered.arguments().stream().map(arg -> type(graph,arg)).toList());
                assertSame(orderedSignature.result(),type(graph,ordered));
                noTarget(graph,ordered);
                final var named = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"named")));
                assertEquals(List.of(function(graph,"named").parameters().getFirst()),targets(graph,named,Relation.REFERS_TO));
                assertSame(type(graph,apply.getFirst()),type(graph,named));
                assertTrue(targets(graph,named,Relation.CALLS).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void invalidArityNonfunctionAndImpossibleArgumentReportPreciselyAndRecover() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(INVALID);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidCallArity","type.invalidCallArity","type.nonCallableExpression",
                    "type.incompatibleCallArgument","type.incompatibleCallArgument"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("(*p)()","(*p)(x,x)","(x)","1.0","x"),errors.stream().map(n -> text(INVALID,n)).toList());
                assertEquals(List.of(List.of("1","0"),List.of("1","2"),List.of("INT"),
                    List.of("1","POINTER","DOUBLE"),List.of("1","INT","POINTER")),errors.stream().map(Diagnostic::parameters).toList());
                final var calls = graph.treeNodes().stream().filter(ExpressionCall.class::isInstance).map(ExpressionCall.class::cast).toList();
                final var good = List.of(returned(graph,"bad"),returned(graph,"arg"),returned(graph,"pointerArg"));
                for (final var call : calls) {
                    noTarget(graph,call);
                    if (good.contains(call)) assertEquals(ComputedType.Kind.INT,type(graph,call).kind());
                    else assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                }
            }
        }
    }

    @Test
    void unsupportedConversionsAndUnknownArgumentsNeverCauseAnIncorrectDiagnostic() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(BOUNDARIES);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final var name : List.of("unknown","numeric","nullPointer","pointerBool","ref","variadic","classArg")) {
                    final var call = returned(graph,name);
                    noTarget(graph,call);
                    assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty(),name);
                }
                assertTrue(DiagnosticCollector.collect(graph).stream().noneMatch(n ->
                    n.code().equals("type.invalidCallArity") || n.code().equals("type.incompatibleCallArgument")
                        || n.code().equals("type.nonCallableExpression")));
                assertEquals(ComputedType.Kind.INT,type(graph,returned(graph,"trailing")).kind());
            }
        }
    }

    @Test
    void diagnosticsOffAndUnevaluatedCallsStillRespectProofBoundaries() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build();
        try (var parser = new Parser(config)) {
            final var raw = parser.parse(INVALID);
            assertTrue(DiagnosticCollector.collect(raw).isEmpty());
            assertEquals(ComputedType.Kind.INT,type(raw,returned(raw,"bad")).kind());
            // The graph exposes a set, not lexical traversal order. Select
            // the actual wrong-arity call rather than an arbitrary occurrence.
            final var first = raw.treeNodes().stream().filter(ExpressionCall.class::isInstance)
                .filter(node -> text(INVALID,node).equals("(*p)()")).findFirst().orElseThrow();
            assertTrue(targets(raw,first,Relation.HAS_TYPE).isEmpty());
        }
        final var constants = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CONSTANTS).build();
        try (var parser = new Parser(constants)) {
            final var raw = parser.parse("int g(int (*p)(int)){return sizeof((*p)(1));}");
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var call = graph.treeNodes().stream().filter(ExpressionCall.class::isInstance)
                    .map(ExpressionCall.class::cast).findFirst().orElseThrow();
                assertEquals(ComputedType.Kind.INT,type(graph,call).kind());
                noTarget(graph,call);
                assertTrue(graph.incoming(call,Relation.CFG_EVALUATES).isEmpty());
            }
        }
    }

    private static ExpressionCall returned(final Graph graph, final String name) {
        return assertInstanceOf(ExpressionCall.class,CppFunctionTypeTest.returned(function(graph,name)));
    }

    private static void noTarget(final Graph graph, final ExpressionCall call) {
        assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
        assertTrue(call.arguments().stream().allMatch(arg -> targets(graph,arg,Relation.DFG_ARGUMENT).isEmpty()));
        assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
    }
}
