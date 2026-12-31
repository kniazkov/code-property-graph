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
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppDefaultPhaseTest {
    private static final String SOURCE = """
        int global; const int *ptr;
        int next(int);
        double f(double x=next(global));
        void addr(const int *p=&global);
        void assign(const int *p=(ptr=&global));
        int size(int n=sizeof(next(1)));
        int sub(char ch="abc"[1]);
        int *ordinary=&global; double value=4;
        int run(){return next(1);}
        double omitted(){return f();}
        char letter(){return "abc"[1];}
        """;

    @Test
    void selectedProductsPreservePublicBoundaries() throws Exception {
        for (final var selected : List.of(List.<AnalysisResult>of(), List.of(AnalysisResult.HAS_TYPE),
            List.of(AnalysisResult.CALLS), List.of(AnalysisResult.DFG), List.of(AnalysisResult.CONSTANTS),
            List.of(AnalysisResult.CALLS, AnalysisResult.HAS_TYPE),
            List.of(AnalysisResult.CALL_LOOKUP), List.of(AnalysisResult.DEFAULT_ARGUMENTS))) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) config.analysis(selected.toArray(AnalysisResult[]::new));
            final boolean conversions = selected.isEmpty() || selected.contains(AnalysisResult.HAS_TYPE);
            final boolean executed = selected.isEmpty() || selected.contains(AnalysisResult.CALLS)
                || selected.contains(AnalysisResult.DFG);
            final boolean expressionTypes = conversions || executed || selected.contains(AnalysisResult.CONSTANTS);
            try (var parser = new Parser(config.build())) {
                final var raw = parser.parse(SOURCE);
                for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                    final var parameter = function(graph,"f").parameters().getFirst();
                    final var nativeCall = parameter.defaultArgument().orElseThrow();
                    final var ordinaryCall = CppFunctionTypeTest.returned(function(graph,"run"));
                    final var omit = assertInstanceOf(NamedCall.class, CppFunctionTypeTest.returned(function(graph,"omitted")));
                    assertTrue(omit.arguments().isEmpty());
                    if (executed) {
                        final var effective = graph.effectiveArguments(omit).orElseThrow();
                        if (conversions) {
                            final var f = function(graph,"f");
                            assertEquals(EffectiveArguments.Status.COMPLETE,effective.status());
                            assertSame(f,effective.target().orElseThrow());
                            assertEquals(List.of(f),targets(graph,omit,Relation.CALLS));
                            assertSame(type(graph,f),type(graph,omit));
                            final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,effective.slots().getFirst());
                            assertSame(parameter,slot.parameter());
                            assertSame(nativeCall,slot.source());
                            assertSame(target(graph,parameter,Relation.HAS_CONVERSION),slot.conversion().orElseThrow());
                            assertSame(type(graph,parameter),type(graph,slot.application()));
                        } else {
                            assertTrue(targets(graph,omit,Relation.CALLS).isEmpty());
                            assertEquals(EffectiveArguments.Status.UNPROVEN,effective.status());
                            assertTrue(effective.target().isEmpty());
                            assertTrue(effective.slots().isEmpty());
                        }
                    } else {
                        assertTrue(targets(graph,omit,Relation.CALLS).isEmpty());
                        assertFalse(graph.hasEffectiveArgumentFacts(omit));
                    }
                    assertTrue(targets(graph,nativeCall,Relation.CALLS).isEmpty());
                    assertEquals(expressionTypes ? List.of(function(graph,"next")) : List.of(),
                        targets(graph,nativeCall,Relation.DEFAULT_CALL_TARGET));
                    assertEquals(executed ? List.of(function(graph,"next")) : List.of(),
                        targets(graph,ordinaryCall,Relation.CALLS));
                    assertEquals(conversions ? 1 : 0,targets(graph,parameter,Relation.HAS_CONVERSION).size());
                    final var addressParameter = function(graph,"addr").parameters().getFirst();
                    assertEquals(conversions ? 1 : 0,targets(graph,addressParameter,Relation.HAS_CONVERSION).size());
                    final var assignment = graph.treeNodes().stream().filter(Assignment.class::isInstance)
                        .map(Assignment.class::cast).findFirst().orElseThrow();
                    assertEquals(conversions ? 1 : 0,targets(graph,assignment,Relation.HAS_CONVERSION).size());
                    if (expressionTypes) {
                        assertSame(type(graph,function(graph,"next")),type(graph,nativeCall));
                        final var ordinary = declarator(graph,"ordinary");
                        assertSame(type(graph,addressParameter.defaultArgument().orElseThrow()),
                            type(graph,ordinary.initializer().orElseThrow()));
                        final var defSub = function(graph,"sub").parameters().getFirst().defaultArgument().orElseThrow();
                        final var ordinarySub = CppFunctionTypeTest.returned(function(graph,"letter"));
                        assertSame(type(graph,defSub),type(graph,ordinarySub));
                        final var defDecay = target(graph,defSub,Relation.HAS_CONVERSION);
                        final var ordinaryDecay = target(graph,ordinarySub,Relation.HAS_CONVERSION);
                        assertSame(type(graph,defDecay),type(graph,ordinaryDecay));
                    }
                    if (conversions) {
                        final var converted = target(graph,parameter,Relation.HAS_CONVERSION);
                        assertSame(nativeCall,target(graph,converted,Relation.CONVERSION_SOURCE));
                        assertSame(type(graph,parameter),type(graph,converted));
                        assertEquals(1, targets(graph,declarator(graph,"value"),Relation.HAS_CONVERSION).size());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void syntaxAndRecoveryKeepWrittenNativeTypesAndDoNotApplyDefaults() throws Exception {
        final var source = "int (*bad)(int n=1); int miss(int x=); int tail(){return 3;}";
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = parser.parse(source);
            assertTrue(graph.nodes().stream().noneMatch(ComputedType.class::isInstance));
        }
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var bad = graph.treeNodes().stream().filter(Parameter.class::isInstance).map(Parameter.class::cast)
                    .filter(p -> p.defaultArgument().orElse(null) instanceof IntegerLiteral).findFirst().orElseThrow();
                assertEquals(ComputedType.Kind.INT,type(graph,bad.defaultArgument().orElseThrow()).kind());
                assertTrue(targets(graph,bad,Relation.HAS_CONVERSION).isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,CppFunctionTypeTest.returned(function(graph,"tail"))).kind());
                assertTrue(graph.nodes().stream().noneMatch(DefaultApplication.class::isInstance));
                assertFalse(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    private static Declarator declarator(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d -> d.name().equals(name)).findFirst().orElseThrow();
    }

}
