/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppDefaultNameBindingTest {
    private static final String FORBIDDEN = "int x; int f(int x, int a=x); int self(int n=n); "
        + "void body(){int x=1; int local(int a=x); static int st=1; int s(int a=st); "
        + "extern int ex; int e(int a=ex); int legal(int a=sizeof(x));} "
        + "int legalParam(int a, int b=sizeof(a)); int after();";

    @Test
    void exactGoatDefaultUsesDeclarationRatherThanCallerAndSelectedPasses() throws Exception {
        final var path = Path.of("src/test/resources/fixtures/cpp/03/functions/default-name-binding.cpp");
        final var source = Files.readString(path);
        assertEquals("int x; int f(int a = x); int g() { int x = 2; return f(); }\n", source);
        for (final var selection : List.of(List.<AnalysisResult>of(), List.of(AnalysisResult.REFERS_TO),
            List.of(AnalysisResult.HAS_TYPE), List.of(AnalysisResult.CALLS), List.of(AnalysisResult.CALL_LOOKUP),
            List.of(AnalysisResult.DEFAULT_ARGUMENTS), List.of(AnalysisResult.DIAGNOSTICS))) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selection.isEmpty()) config.analysis(selection.toArray(AnalysisResult[]::new));
            try (var parser = new Parser(config.build())) {
                final var raw = parser.parse(new StringSource(path.toString(), source));
                for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                    final var parameter = function(graph,"f").parameters().getFirst();
                    final var variable = assertInstanceOf(Variable.class,parameter.defaultArgument().orElseThrow());
                    assertSame(parameter,graph.parent(variable).orElseThrow());
                    assertEquals("x",text(source,variable));
                    assertEquals(source.indexOf("= x")+2,variable.fragment().orElseThrow().begin().offset());
                    final boolean typed = selection.isEmpty() || selection.contains(AnalysisResult.HAS_TYPE)
                        || selection.contains(AnalysisResult.CALLS);
                    if (typed || selection.contains(AnalysisResult.REFERS_TO)) {
                        final Node declaration = target(graph,variable,Relation.REFERS_TO);
                        assertInstanceOf(Declarator.class,declaration);
                        assertEquals(source.indexOf('x'),declaration.fragment().orElseThrow().begin().offset());
                        assertInstanceOf(TranslationUnit.class,graph.parent(graph.parent(declaration).orElseThrow()).orElseThrow());
                    } else assertTrue(targets(graph,variable,Relation.REFERS_TO).isEmpty());
                    if (typed) assertEquals(ComputedType.Kind.INT,type(graph,variable).kind());
                    else assertTrue(targets(graph,variable,Relation.HAS_TYPE).isEmpty());
                    assertFalse(graph.property(variable,Properties.INVALID_DEFAULT_NAME).orElse(false));
                    noExecution(graph,variable);
                    final var call = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"g")));
                    assertTrue(call.arguments().isEmpty());
                    if (selection.isEmpty() || selection.contains(AnalysisResult.CALLS)) {
                        assertEquals(List.of(function(graph,"f")),targets(graph,call,Relation.CALLS));
                        final var plan = graph.effectiveArguments(call).orElseThrow();
                        assertEquals(EffectiveArguments.Status.COMPLETE,plan.status());
                        final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,plan.slots().getFirst());
                        assertSame(parameter,slot.parameter());
                        assertSame(variable,slot.source());
                        assertTrue(targets(graph,variable,Relation.CALLS).isEmpty());
                    } else {
                        assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                        assertFalse(graph.hasEffectiveArgumentFacts(call));
                    }
                }
            }
        }
    }

    @Test
    void invalidNamesRetainLexicalTargetsAndDoNotAcquireValueTypeEvenWithDiagnosticsOff() throws Exception {
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var raw = parser.parse(FORBIDDEN);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    for (final var name : List.of("f","self","local","s","e")) {
                        final var parameter = function(graph,name).parameters().getLast();
                        final var use = assertInstanceOf(Variable.class,parameter.defaultArgument().orElseThrow());
                        final var declaration = target(graph,use,Relation.REFERS_TO);
                        if (name.equals("f")) assertSame(function(graph,"f").parameters().getFirst(),declaration);
                        else if (name.equals("self")) assertSame(parameter,declaration);
                        else assertInstanceOf(Block.class,graph.parent(graph.parent(declaration).orElseThrow()).orElseThrow());
                        assertTrue(graph.property(use,Properties.INVALID_DEFAULT_NAME).orElse(false));
                        assertTrue(targets(graph,use,Relation.HAS_TYPE).isEmpty());
                        noExecution(graph,use);
                        final var diagnostics = targets(graph,use,Relation.HAS_DIAGNOSTIC);
                        if (level == DiagnosticLevel.OFF) assertTrue(diagnostics.isEmpty());
                        else {
                            final var diagnostic = assertInstanceOf(Diagnostic.class,diagnostics.getFirst());
                            assertEquals(DiagnosticCodes.INVALID_DEFAULT_NAME,diagnostic.code());
                            final var expected = use.fragment().orElseThrow();
                            final var actual = diagnostic.fragment().orElseThrow();
                            assertEquals(expected.source().name(),actual.source().name());
                            assertEquals(expected.begin(),actual.begin());
                            assertEquals(expected.end(),actual.end());
                            assertEquals(List.of(use.name()),diagnostic.parameters());
                        }
                    }
                    for (final var name : List.of("legal","legalParam")) {
                        final var size = assertInstanceOf(Sizeof.class,function(graph,name).parameters().getLast().defaultArgument().orElseThrow());
                        final var group = assertInstanceOf(Grouping.class,size.expression().orElseThrow());
                        final var use = assertInstanceOf(Variable.class,group.expression());
                        assertFalse(graph.property(use,Properties.INVALID_DEFAULT_NAME).orElse(false));
                        assertEquals(ComputedType.Kind.INT,type(graph,use).kind());
                        assertEquals(1,targets(graph,use,Relation.REFERS_TO).size());
                        noExecution(graph,use);
                    }
                    assertEquals(level == DiagnosticLevel.OFF ? 0 : 5,DiagnosticCollector.collect(graph).stream()
                        .filter(d -> DiagnosticCodes.INVALID_DEFAULT_NAME.equals(d.code())).count());
                    assertNotNull(function(graph,"after"));
                }
            }
        }
    }

    @Test
    void selectedReferencesBindActualCallArgumentsButNotNamedCallItself() throws Exception {
        final String source = "int next(int); int x; int f(int a=next(x)); int h(int x, int a=x);";
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.REFERS_TO).build())) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var call = assertInstanceOf(NamedCall.class,function(graph,"f").parameters().getFirst().defaultArgument().orElseThrow());
                final var argument = assertInstanceOf(Variable.class,call.arguments().getFirst());
                assertInstanceOf(Declarator.class,target(graph,argument,Relation.REFERS_TO));
                assertTrue(targets(graph,argument,Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,call,Relation.REFERS_TO).isEmpty());
                assertFalse(graph.hasCallLookupFacts(call));
                noExecution(graph,call);
                final var h = function(graph,"h");
                final var invalid = h.parameters().getLast().defaultArgument().orElseThrow();
                assertSame(h.parameters().getFirst(),target(graph,invalid,Relation.REFERS_TO));
                assertTrue(graph.property(invalid,Properties.INVALID_DEFAULT_NAME).orElse(false));
                assertTrue(targets(graph,invalid,Relation.HAS_TYPE).isEmpty());
                assertEquals(DiagnosticCodes.INVALID_DEFAULT_NAME,
                    assertInstanceOf(Diagnostic.class,target(graph,invalid,Relation.HAS_DIAGNOSTIC)).code());
            }
        }
    }

    @Test
    void lateUnknownAndInvalidPlacementStayConservative() throws Exception {
        final String source = "#if 0\nint hidden;\n#endif\nint f(int a=late); int late; "
            + "int g(int a=hidden); int (*p)(int a=late); int bad(int a=); int tail(int a=late);";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final var name : List.of("f","g")) {
                    final var use = function(graph,name).parameters().getFirst().defaultArgument().orElseThrow();
                    assertTrue(targets(graph,use,Relation.REFERS_TO).isEmpty());
                    assertTrue(targets(graph,use,Relation.HAS_TYPE).isEmpty());
                    assertFalse(graph.property(use,Properties.INVALID_DEFAULT_NAME).orElse(false));
                }
                assertEquals(1,targets(graph,function(graph,"tail").parameters().getFirst().defaultArgument().orElseThrow(),Relation.REFERS_TO).size());
                assertInstanceOf(ErrorExpression.class,function(graph,"bad").parameters().getFirst().defaultArgument().orElseThrow());
                final var invalid = graph.treeNodes().stream().filter(Parameter.class::isInstance).map(Parameter.class::cast)
                    .filter(p -> graph.parent(p).orElse(null) instanceof FunctionSuffix suffix
                        && graph.parent(suffix).orElse(null) != null
                        && p.fragment().orElseThrow().begin().offset() > source.indexOf("(*p)")
                        && p.fragment().orElseThrow().end().offset() < source.indexOf("int bad"))
                    .findFirst().orElseThrow();
                assertTrue(targets(graph,invalid.defaultArgument().orElseThrow(),Relation.REFERS_TO).isEmpty());
            }
        }
    }

    private static Function function(final Graph graph, final String name) {
        final var matches = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name)).toList();
        assertEquals(1,matches.size(),name);
        return matches.getFirst();
    }

    private static void noExecution(final Graph graph,final Node use) {
        assertTrue(targets(graph,use,Relation.CALLS).isEmpty());
        assertTrue(graph.incoming(use,Relation.CFG_EVALUATES).isEmpty());
        assertTrue(graph.incoming(use,Relation.DFG_RETURN).isEmpty());
    }
}
