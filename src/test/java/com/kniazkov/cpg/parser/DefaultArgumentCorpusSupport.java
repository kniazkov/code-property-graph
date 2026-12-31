/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.graph.DefaultArguments;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.DataFlowOccurrence;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class DefaultArgumentCorpusSupport {
    private DefaultArgumentCorpusSupport() { }

    record View(Graph graph, boolean selected) { }

    record Corpus(Path path, String source, List<View> views) { }

    static Corpus original(final int paragraph) throws Exception {
        final var path = Path.of("specifications/cpp/03/tests/8.3.6-" + paragraph
            + "/t_8_3_6_" + paragraph + "_001.cpp");
        final String source = Files.readString(path);
        final var views = new ArrayList<View>();
        for (final boolean selected : List.of(false,true)) {
            // Keep the original source and include; a controlled declaration
            // stands in for the library macro only for CPG parsing. The
            // independent C++03 executable uses the real standard header.
            final var builder = ParserConfiguration.builder(Language.CPP03)
                .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert","void assert(bool);\n")))
                .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of()));
            if (selected) builder.analysis(AnalysisResult.DEFAULT_ARGUMENTS);
            try (var parser = new Parser(builder.build())) {
                final var raw = parser.parse(new StringSource(path.toString(),source));
                for (final var graph : variants(raw)) views.add(new View(graph,selected));
            }
        }
        return new Corpus(path,source,List.copyOf(views));
    }

    static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }

    static List<Function> functions(final Graph graph, final String name) {
        return assertInstanceOf(TranslationUnit.class,graph.root()).functions().stream()
            .filter(f -> f.name().equals(name)).toList();
    }

    static NamedCall call(final Graph graph, final String name) {
        final var found = graph.treeNodes().stream().filter(NamedCall.class::isInstance)
            .map(NamedCall.class::cast).filter(call -> call.name().equals(name)).toList();
        assertEquals(1,found.size(),name);
        return found.getFirst();
    }

    static String text(final String source, final Node node) {
        final var range = node.fragment().orElseThrow();
        return source.substring(range.begin().offset(),range.end().offset());
    }

    static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }

    static ComputedType type(final Graph graph, final Node node) {
        final var types = targets(graph,node,Relation.HAS_TYPE);
        assertEquals(1,types.size());
        return assertInstanceOf(ComputedType.class,types.getFirst());
    }

    static DefaultArguments available(final Graph graph, final Function function, final DefaultArguments.Status status) {
        assertTrue(graph.hasDefaultArgumentFacts(function),function.name());
        final var result = graph.defaultArguments(function).orElseThrow();
        assertEquals(status,result.status());
        assertEquals(result.slots().size(),graph.property(function,Properties.DEFAULT_ARGUMENT_COUNT).orElseThrow());
        for (final var slot : result.slots()) {
            assertTrue(targets(graph,function,Relation.AVAILABLE_DEFAULT).contains(slot.parameter()));
            assertSame(slot.parameter(),graph.parent(slot.expression()).orElseThrow());
        }
        return result;
    }

    static void ownDefault(final Graph graph, final String source, final Parameter parameter, final String written,
                           final String expression) {
        final var origin = parameter.defaultArgument().orElseThrow();
        assertEquals(written,text(source,parameter));
        assertEquals(expression,text(source,origin));
        assertSame(parameter,graph.parent(origin).orElseThrow());
        assertEquals(parameter.fragment().orElseThrow().source().name(),origin.fragment().orElseThrow().source().name());
        assertEquals(List.of(origin),parameter.children(com.kniazkov.cpg.tree.Identifiers.DEFAULT_ARGUMENT));
    }

    static void omitted(final Graph graph, final NamedCall call, final List<Function> candidates,
                        final boolean selected) {
        if (selected) {
            assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
            assertTrue(call.arguments().stream().allMatch(arg -> targets(graph,arg,Relation.DFG_ARGUMENT).isEmpty()));
            // Availability remains independently selected, not an invocation product.
            assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
            assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
            assertFalse(graph.hasCallLookupFacts(call));
            assertFalse(graph.hasEffectiveArgumentFacts(call));
        } else {
            assertEquals(candidates,graph.callLookup(call).orElseThrow().candidates());
            final var target = candidates.stream().filter(f -> f.bodyOptional().isPresent()).findFirst()
                .orElse(candidates.getFirst());
            final var plan = graph.effectiveArguments(call).orElseThrow();
            assertEquals(EffectiveArguments.Status.COMPLETE,plan.status());
            assertSame(target,plan.target().orElseThrow());
            assertEquals(List.of(target),targets(graph,call,Relation.CALLS));
            assertSame(type(graph,target),type(graph,call));
            final var available = graph.defaultArguments(candidates.getLast()).orElseThrow();
            final var signature = graph.functionSignature(graph.functionType(target).orElseThrow()).orElseThrow();
            assertEquals(signature.parameters().size(),plan.slots().size());
            for (final var slot : plan.slots()) {
                assertSame(signature.parameters().get(slot.position()),slot.type());
                if (slot.position() < call.arguments().size()) {
                    assertSame(call.arguments().get(slot.position()),assertInstanceOf(EffectiveArguments.Written.class,slot).source());
                } else {
                    final var value = assertInstanceOf(EffectiveArguments.Defaulted.class,slot);
                    final var origin = available.slots().stream().filter(d -> d.position() == slot.position()).findFirst().orElseThrow();
                    assertSame(origin.parameter(),value.parameter());
                    assertSame(origin.expression(),value.source());
                    assertSame(value.parameter(),graph.parent(value.source()).orElseThrow());
                    assertTrue(graph.parent(value.application()).isEmpty());
                    assertEquals(java.util.Set.of(call),graph.incoming(value.application(),Relation.HAS_DEFAULT_APPLICATION));
                    assertTrue(value.conversion().isEmpty());
                    assertTrue(targets(graph,value.source(),Relation.CALLS).isEmpty());
                    assertTrue(graph.incoming(value.source(),Relation.CFG_EVALUATES).isEmpty());
                    assertTrue(graph.edges(value.source()).stream().noneMatch(edge -> edge.relation().isDataFlow()));
                    assertTrue(graph.incoming(value.source(),Relation.DFG_RETURN).isEmpty());
                }
            }
            // The two original T1 bodies return exactly their actual formal values.
            // Written sources remain written; omitted values are opaque applications.
            final List<Node> origins = plan.slots().stream().map(slot ->
                slot instanceof EffectiveArguments.Defaulted value ? (Node)value.application() : slot.source()).toList();
            assertInvocation(graph,call,target,origins);
        }
    }

    static void assertInvocation(final Graph graph, final NamedCall call, final Function target, final List<Node> origins) {
        final var resultNodes = graph.incoming(call,Relation.DFG_RETURN);
        assertEquals(1,resultNodes.size());
        final var result = assertInstanceOf(DataFlowOccurrence.class,resultNodes.iterator().next());
        assertEquals(List.of(call),targets(graph,result,Relation.FLOW_CALL));
        assertEquals(List.of(assertInstanceOf(Return.class,target.body().statements().getFirst())),
            targets(graph,result,Relation.FLOW_ORIGIN));
        assertEquals(List.of(call),targets(graph,result,Relation.DFG_RETURN));
        final var expected = new java.util.HashSet<Node>(origins);
        for (int position=0;position<origins.size();position++) {
            final Node origin = origins.get(position);
            final var formals = targets(graph,origin,Relation.DFG_ARGUMENT);
            assertEquals(1,formals.size());
            final var formal = assertInstanceOf(DataFlowOccurrence.class,formals.getFirst());
            assertEquals(List.of(target.parameters().get(position)),targets(graph,formal,Relation.FLOW_ORIGIN));
            assertEquals(List.of(call),targets(graph,formal,Relation.FLOW_CALL));
            assertEquals(List.of(result),targets(graph,formal,Relation.DFG_RETURN));
            assertEquals(List.of(result),targets(graph,origin,Relation.DFG_RETURN));
            expected.add(formal);
        }
        assertEquals(expected,graph.incoming(result,Relation.DFG_RETURN));
    }
}
