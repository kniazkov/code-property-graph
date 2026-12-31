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
import com.kniazkov.cpg.analysis.dataflow.DirectCallFlow;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.6/1", title = "Default Arguments", missing = {
    "The original T1/T2 and exact Goat input prove ordinary named calls with a complete visible trailing default list, separate applied slots and opaque contextual CFG/DFG. General default-expression execution and arbitrary side effects are not modeled.",
    "Broader overload viability and ranking, unsupported variadic or indirect/member forms, user-defined and broader conversions, reference binding (#448), class/member and qualified contexts (#385, #386, #415), namespace/associated lookup (#395, #435) and template contexts (#550) remain unproved."
})
class CppDefaultArgumentsStatementTest {

    @Test
    void t1OriginalTrailingArgumentIsAppliedAtItsOwnCall() throws Exception {
        final var original = CppDefaultBindingCorpus.original("8.3.6/1");
        for (final var graph : original.graphs()) {
            final var target = function(graph,"f");
            final var uses = calls(graph,"f");
            assertEquals(List.of("f(1)","f(1, 2)"),uses.stream().map(c -> text(original.source(),c)).toList());
            final var omitted = uses.getFirst();
            assertEquals(1,omitted.arguments().size());
            assertEquals(List.of(target),targets(graph,omitted,Relation.CALLS));
            assertSame(type(graph,target),type(graph,omitted));
            final var plan = complete(graph,omitted,target);
            assertEquals(2,plan.slots().size());
            final var written = assertInstanceOf(EffectiveArguments.Written.class,plan.slots().getFirst());
            final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,plan.slots().getLast());
            assertSame(omitted.arguments().getFirst(),written.source());
            assertEquals(1,slot.position());
            final var parameter = target.parameters().get(1);
            assertSame(parameter,slot.parameter());
            CppDefaultBindingCorpus.ownDefault(graph,original.source(),parameter,"int b = 3","3");
            assertEquals(3,assertInstanceOf(IntegerLiteral.class,slot.source()).value());
            assertSame(type(graph,parameter),slot.type());
            assertTrue(slot.conversion().isEmpty());
            final var occurrence = context(graph,omitted,slot);
            final var group = graph.incoming(occurrence,Relation.CFG_EVALUATES).iterator().next();
            assertInstanceOf(UnorderedEvaluation.class,group);
            assertEquals(Set.of(occurrence,written.source()),Set.copyOf(targets(graph,group,Relation.CFG_EVALUATES)));
            assertEquals(List.of(omitted),targets(graph,group,Relation.CFG_NEXT));
            assertTrue(targets(graph,occurrence,Relation.CFG_NEXT).isEmpty());
            assertDirectBodyFlow(graph,omitted,target,List.of(written.source(),slot.application()));
            CppDefaultBindingCorpus.noStoredExecution(graph,slot.source());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void t2OriginalWrittenArgumentOverridesDefaultWithoutAnApplication() throws Exception {
        final var original = CppDefaultBindingCorpus.original("8.3.6/1");
        for (final var graph : original.graphs()) {
            final var target = function(graph,"f");
            final var explicit = calls(graph,"f").getLast();
            assertEquals("f(1, 2)",text(original.source(),explicit));
            assertEquals(List.of("1","2"),explicit.arguments().stream().map(a -> text(original.source(),a)).toList());
            final var plan = complete(graph,explicit,target);
            assertEquals(2,plan.slots().size());
            for (int i=0;i<2;i++) {
                final var slot = assertInstanceOf(EffectiveArguments.Written.class,plan.slots().get(i));
                assertEquals(i,slot.position());
                assertSame(explicit.arguments().get(i),slot.source());
                assertSame(type(graph,target.parameters().get(i)),slot.type());
            }
            assertTrue(targets(graph,explicit,Relation.HAS_DEFAULT_APPLICATION).isEmpty());
            assertTrue(graph.incoming(explicit,Relation.CFG_DEFAULT_CALL).isEmpty());
            assertDirectBodyFlow(graph,explicit,target,List.copyOf(explicit.arguments()));
            final var stored = target.parameters().getLast().defaultArgument().orElseThrow();
            assertEquals(3,assertInstanceOf(IntegerLiteral.class,stored).value());
            CppDefaultBindingCorpus.noStoredExecution(graph,stored);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void exactGoatSourceSeparatesOmittedAndExplicitWithoutBorrowingPrototypeBody() throws Exception {
        final var file = Path.of("src/test/resources/fixtures/cpp/03/functions/effective-default-arguments.cpp");
        final String source = Files.readString(file);
        assertEquals("int next(); int f(int x = next()); int g() { return f() + f(2); }\n",source);
        for (final var selection : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.CALLS),
                List.of(AnalysisResult.DFG),List.of(AnalysisResult.CFG),List.of(AnalysisResult.CFG,AnalysisResult.CALLS))) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selection.isEmpty()) config.analysis(selection.toArray(AnalysisResult[]::new));
            try (var parser = new Parser(config.build())) {
                for (final var graph : CppDefaultBindingCorpus.variants(parser.parse(new StringSource(file.toString(),source)))) {
                    final var target = function(graph,"f");
                    assertTrue(target.bodyOptional().isEmpty());
                    final var uses = calls(graph,"f");
                    assertEquals(List.of(0,1),uses.stream().map(c -> c.arguments().size()).toList());
                    assertEquals(List.of("f()","f(2)"),uses.stream().map(c -> text(source,c)).toList());
                    final var parameter = target.parameters().getFirst();
                    final var stored = assertInstanceOf(NamedCall.class,parameter.defaultArgument().orElseThrow());
                    assertEquals("next()",text(source,stored));
                    assertSame(parameter,graph.parent(stored).orElseThrow());
                    CppDefaultBindingCorpus.noStoredExecution(graph,stored);
                    final boolean selectedCalls = selection.isEmpty() || selection.contains(AnalysisResult.CALLS)
                        || selection.contains(AnalysisResult.DFG);
                    if (!selectedCalls) {
                        assertFalse(graph.hasEffectiveArgumentFacts(uses.getFirst()));
                        assertTrue(graph.incoming(uses.getFirst(),Relation.CFG_DEFAULT_CALL).isEmpty());
                        assertTrue(targets(graph,uses.getFirst(),Relation.CALLS).isEmpty());
                    } else {
                        final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,
                            complete(graph,uses.getFirst(),target).slots().getFirst());
                        final var written = assertInstanceOf(EffectiveArguments.Written.class,
                            complete(graph,uses.getLast(),target).slots().getFirst());
                        assertSame(stored,slot.source());
                        assertSame(uses.getLast().arguments().getFirst(),written.source());
                        assertEquals(List.of(function(graph,"next")),targets(graph,stored,Relation.DEFAULT_CALL_TARGET));
                        assertTrue(targets(graph,uses.getLast(),Relation.HAS_DEFAULT_APPLICATION).isEmpty());
                        if (selection.isEmpty() || selection.contains(AnalysisResult.DFG) || selection.contains(AnalysisResult.CFG)) {
                            final var occurrence = context(graph,uses.getFirst(),slot);
                            assertEquals(List.of(function(graph,"next")),targets(graph,occurrence,Relation.CFG_DEFAULT_CALL_TARGET));
                            assertEquals(List.of(uses.getFirst()),targets(graph,occurrence,Relation.CFG_NEXT));
                        } else assertTrue(graph.incoming(uses.getFirst(),Relation.CFG_DEFAULT_CALL).isEmpty());
                        assertTrue(targets(graph,slot.application(),Relation.DFG_ARGUMENT).isEmpty());
                        assertTrue(targets(graph,slot.application(),Relation.DFG_RETURN).isEmpty());
                    }
                    for (final var call : uses) assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void repeatedApplicationsAndExplicitControlRetainIndependentCfgAndDfg() throws Exception {
        final var file = Path.of("src/test/resources/fixtures/cpp/03/functions/effective-default-runtime.cpp");
        final String source = Files.readString(file);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : CppDefaultBindingCorpus.variants(parser.parse(new StringSource(file.toString(),source)))) {
                final var functions = CppDefaultBindingCorpus.functions(graph,"f");
                assertEquals(2,functions.size());
                final var prototype = functions.getFirst();
                final var definition = functions.getLast();
                assertTrue(prototype.bodyOptional().isEmpty());
                assertTrue(definition.bodyOptional().isPresent());
                assertSame(graph.functionType(prototype).orElseThrow(),graph.functionType(definition).orElseThrow());
                assertSame(type(graph,prototype),type(graph,definition));
                final var uses = calls(graph,"f");
                assertEquals(List.of(0,1,0,0),uses.stream().map(c -> c.arguments().size()).toList());
                final var applications = new HashSet<DefaultApplication>();
                final var evaluations = new HashSet<Node>();
                for (final var call : List.of(uses.getFirst(),uses.get(2),uses.getLast())) {
                    final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,
                        complete(graph,call,definition).slots().getFirst());
                    assertSame(prototype.parameters().getFirst(),slot.parameter());
                    assertTrue(applications.add(slot.application()));
                    final var occurrence = context(graph,call,slot);
                    assertTrue(evaluations.add(occurrence));
                    assertEquals(List.of(function(graph,"next")),targets(graph,occurrence,Relation.CFG_DEFAULT_CALL_TARGET));
                    assertEquals(List.of(call),targets(graph,occurrence,Relation.CFG_NEXT));
                    assertDirectBodyFlow(graph,call,definition,List.of(slot.application()));
                    assertEquals(Set.of(slot.application()),DirectCallFlow.forCall(graph,
                        function(graph,call==uses.getFirst()?"g":"two"),call).orElseThrow().resultSources());
                }
                assertEquals(3,applications.size());
                assertEquals(3,evaluations.size());
                final var left = graph.incoming(uses.get(2),Relation.CFG_DEFAULT_CALL).iterator().next();
                final var right = graph.incoming(uses.getLast(),Relation.CFG_DEFAULT_CALL).iterator().next();
                final var group = graph.incoming(left,Relation.CFG_EVALUATES).iterator().next();
                assertSame(group,graph.incoming(right,Relation.CFG_EVALUATES).iterator().next());
                assertEquals(Set.of(left,right),Set.copyOf(targets(graph,group,Relation.CFG_EVALUATES)));
                assertFalse(targets(graph,left,Relation.CFG_NEXT).contains(right));
                assertFalse(targets(graph,right,Relation.CFG_NEXT).contains(left));
                assertTrue(targets(graph,uses.get(1),Relation.HAS_DEFAULT_APPLICATION).isEmpty());
                assertDirectBodyFlow(graph,uses.get(1),definition,List.copyOf(uses.get(1).arguments()));
                final var stored = prototype.parameters().getFirst().defaultArgument().orElseThrow();
                CppDefaultBindingCorpus.noStoredExecution(graph,stored);
                // The runtime counter is checked by independent real C++ executables, not inferred by CPG.
                assertTrue(graph.incoming(stored,Relation.DFG_READ).isEmpty());
            }
        }
    }

    static List<NamedCall> calls(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(c -> c.name().equals(name)).sorted(Comparator.comparingInt(c -> c.fragment().orElseThrow().begin().offset())).toList();
    }

    private static EffectiveArguments complete(final Graph graph, final NamedCall call, final Function target) {
        final var plan = graph.effectiveArguments(call).orElseThrow();
        assertEquals(EffectiveArguments.Status.COMPLETE,plan.status());
        assertSame(target,plan.target().orElseThrow());
        assertEquals(List.of(target),targets(graph,call,Relation.CALLS));
        assertSame(type(graph,target),type(graph,call));
        return plan;
    }

    private static Node context(final Graph graph, final NamedCall call, final EffectiveArguments.Defaulted slot) {
        assertSame(slot.parameter(),graph.parent(slot.source()).orElseThrow());
        final var range = slot.source().fragment().orElseThrow();
        final var app = slot.application();
        assertTrue(graph.parent(app).isEmpty());
        assertFalse(graph.treeNodes().contains(app));
        assertEquals(Set.of(call),graph.incoming(app,Relation.HAS_DEFAULT_APPLICATION));
        assertEquals(List.of(slot.source()),targets(graph,app,Relation.APPLICATION_EXPRESSION));
        assertEquals(List.of(slot.parameter()),targets(graph,app,Relation.APPLICATION_PARAMETER));
        assertSame(slot.type(),type(graph,app));
        final var copy = app.fragment().orElseThrow();
        assertEquals(range.source().name(),copy.source().name());
        assertEquals(range.begin(),copy.begin());
        assertEquals(range.end(),copy.end());
        final var incoming = graph.incoming(call,Relation.CFG_DEFAULT_CALL);
        assertEquals(1,incoming.size());
        final var occurrence = assertInstanceOf(DefaultEvaluation.class,incoming.iterator().next());
        assertTrue(graph.parent(occurrence).isEmpty());
        assertEquals(List.of(slot.source()),targets(graph,occurrence,Relation.CFG_DEFAULT_ORIGIN));
        assertEquals(List.of(app),targets(graph,occurrence,Relation.CFG_DEFAULT_APPLICATION));
        assertTrue(graph.edges(occurrence).stream().noneMatch(edge -> edge.relation()==Relation.CALLS || edge.relation().isDataFlow()));
        return occurrence;
    }

    private static void assertDirectBodyFlow(final Graph graph, final NamedCall call, final Function target, final List<Node> origins) {
        final var results = graph.incoming(call,Relation.DFG_RETURN);
        assertEquals(1,results.size());
        final var result = assertInstanceOf(DataFlowOccurrence.class,results.iterator().next());
        assertEquals(List.of(call),targets(graph,result,Relation.FLOW_CALL));
        assertEquals(List.of(assertInstanceOf(Return.class,target.body().statements().getFirst())),targets(graph,result,Relation.FLOW_ORIGIN));
        final var expected = new HashSet<Node>(origins);
        for (int i=0;i<origins.size();i++) {
            final var origin = origins.get(i);
            final var formal = assertInstanceOf(DataFlowOccurrence.class,target(graph,origin,Relation.DFG_ARGUMENT));
            assertEquals(List.of(call),targets(graph,formal,Relation.FLOW_CALL));
            assertEquals(List.of(target.parameters().get(i)),targets(graph,formal,Relation.FLOW_ORIGIN));
            assertEquals(List.of(result),targets(graph,formal,Relation.DFG_RETURN));
            assertTrue(targets(graph,origin,Relation.DFG_RETURN).contains(result));
            expected.add(formal);
        }
        assertEquals(expected,graph.incoming(result,Relation.DFG_RETURN));
        assertEquals(List.of(call),targets(graph,result,Relation.DFG_RETURN));
    }
}
