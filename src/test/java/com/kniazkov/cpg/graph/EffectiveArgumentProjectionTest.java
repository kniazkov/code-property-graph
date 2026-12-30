/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EffectiveArgumentProjectionTest {
    private static final String COMPLETE = EffectiveArguments.Status.COMPLETE.name();
    private static final String UNPROVEN = EffectiveArguments.Status.UNPROVEN.name();
    private static final String PREFIX = "int f(int); int f(int = 3); int foreign(int = 9); "
        + "int g(){return f()+f();} int f(int x){return x;}";

    @Test
    void exactGoatWrittenAndDefaultedSlotsStayDistinctWithoutProducingExecution() throws Exception {
        final var path = Path.of("src/test/resources/fixtures/cpp/03/functions/effective-default-arguments.cpp");
        final String source = Files.readString(path);
        assertEquals("int next(); int f(int x = next()); int g() { return f() + f(2); }\n",source);
        try (var parser = preparedParser()) {
            final var selected = parser.parse(new StringSource(path.toString(),source));
            final var f = functions(selected,"f").getFirst();
            final var written = calls(selected,"f");
            // This pure projection test supplies an actual historical
            // explicit target; the selected parser has no CALLS producer.
            final var raw = selected.edit().addEdge(written.getLast(),f,Relation.CALLS)
                .addEdge(written.getLast(),signature(selected,f).result(),Relation.HAS_TYPE).create();
            assertEquals(List.of(0,1),written.stream().map(c -> c.arguments().size()).toList());
            assertTrue(written.stream().noneMatch(raw::hasEffectiveArgumentFacts));
            assertTrue(written.stream().allMatch(c -> raw.effectiveArguments(c).isEmpty()));
            assertTrue(raw.nodes().stream().noneMatch(DefaultApplication.class::isInstance));
            assertTrue(targets(raw,written.getFirst(),Relation.CALLS).isEmpty());
            assertEquals(List.of(f),targets(raw,written.getLast(),Relation.CALLS));

            final var type = signature(raw,f).parameters().getFirst();
            final var p = f.parameters().getFirst();
            final var builder = raw.edit();
            complete(builder,written.getFirst(),f,1);
            final var application = application(builder,written.getFirst(),0,p,type);
            complete(builder,written.getLast(),f,1);

            final var prepared = builder.create();
            assertSame(raw.root(),prepared.root());
            assertEquals(raw.treeNodes(),prepared.treeNodes());
            for (final var graph : variants(prepared)) {
                final var calls = calls(graph,"f");
                final var function = functions(graph,"f").getFirst();
                final var origin = function.parameters().getFirst().defaultArgument().orElseThrow();
                final var defaulted = graph.effectiveArguments(calls.getFirst()).orElseThrow();
                final var explicit = graph.effectiveArguments(calls.getLast()).orElseThrow();
                assertEquals(EffectiveArguments.Status.COMPLETE,defaulted.status());
                assertSame(function,defaulted.target().orElseThrow());
                final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,defaulted.slots().getFirst());
                assertEquals(0,slot.position());
                assertSame(function.parameters().getFirst(),slot.parameter());
                assertSame(origin,slot.source());
                assertSame(slot.parameter(),graph.parent(origin).orElseThrow());
                assertTrue(graph.parent(slot.application()).isEmpty());
                assertFalse(graph.treeNodes().contains(slot.application()));
                assertEquals(Set.of(calls.getFirst()),graph.incoming(slot.application(),Relation.HAS_DEFAULT_APPLICATION));
                assertSame(signature(graph,function).parameters().getFirst(),slot.type());
                assertTrue(slot.conversion().isEmpty());
                final var sourceRange = origin.fragment().orElseThrow();
                final var appRange = slot.application().fragment().orElseThrow();
                assertEquals(path.toString(),appRange.source().name());
                assertEquals(sourceRange.begin(),appRange.begin());
                assertEquals(sourceRange.end(),appRange.end());
                assertEquals(List.of(0,1),calls.stream().map(c -> c.arguments().size()).toList());
                final var argument = assertInstanceOf(EffectiveArguments.Written.class,explicit.slots().getFirst());
                assertSame(calls.getLast().arguments().getFirst(),argument.source());
                assertSame(function,explicit.target().orElseThrow());
                assertSame(slot.type(),argument.type());
                assertThrows(UnsupportedOperationException.class,() -> defaulted.slots().clear());
                assertTrue(targets(graph,calls.getFirst(),Relation.CALLS).isEmpty());
                assertTrue(targets(graph,origin,Relation.CALLS).isEmpty());
                assertTrue(graph.edges(slot.application()).stream().noneMatch(e -> e.relation().isDataFlow()
                    || e.relation() == Relation.CALLS || e.relation() == Relation.CFG_NEXT));
                assertTrue(graph.incoming(origin,Relation.CFG_EVALUATES).isEmpty());
            }
            assertTrue(prepared.nodes().contains(application));
            assertTrue(raw.effectiveArguments(written.getFirst()).isEmpty());
            // Preparing graph facts does not alter any existing CALLS, CFG,
            // DFG, source ownership, or native expression type.
            for (final Node node : raw.nodes()) {
                final var original = raw.edges(node);
                final var remaining = prepared.edges(node).stream().filter(e -> e.relation() != Relation.EFFECTIVE_TARGET
                    && e.relation() != Relation.HAS_DEFAULT_APPLICATION).collect(java.util.stream.Collectors.toSet());
                assertEquals(original,remaining);
            }
        }
    }

    @Test
    void missingAndWrittenSlotsUseCanonicalTypesAndIndependentPerCallConversionRecords() throws Exception {
        final String source = "int next(); double f(int a = 1, double b = next()); "
            + "double g(){return f()+f()+f(3)+f(4,5.0);}";
        try (var parser = preparedParser()) {
            final var raw = parser.parse(source);
            final var target = functions(raw,"f").getFirst();
            final var params = target.parameters();
            final var types = signature(raw,target).parameters();
            final var converter = assertInstanceOf(ImplicitConversion.class,targets(raw,params.getLast(),Relation.HAS_CONVERSION).getFirst());
            final var builder = raw.edit();
            for (final var call : calls(raw,"f")) {
                complete(builder,call,target,2);
                if (call.arguments().size() == 2) {
                    builder.addEdge(call,target,Relation.CALLS).addEdge(call,signature(raw,target).result(),Relation.HAS_TYPE);
                }
                // Insert in reverse order to ensure the projection sorts by
                // explicit position, not relation iteration order.
                for (int index = 1; index >= call.arguments().size(); index--) {
                    final var app = application(builder,call,index,params.get(index),types.get(index));
                    if (index == 1) builder.addEdge(app,converter,Relation.APPLICATION_CONVERSION);
                }
            }
            for (final var graph : variants(builder.create())) {
                final var all = calls(graph,"f");
                assertEquals(List.of(0,0,1,2),all.stream().map(c -> c.arguments().size()).toList());
                final var f = functions(graph,"f").getFirst();
                final var expected = signature(graph,f).parameters();
                final var p = f.parameters().getLast();
                final var value = p.defaultArgument().orElseThrow();
                final var conversion = assertInstanceOf(ImplicitConversion.class,targets(graph,p,Relation.HAS_CONVERSION).getFirst());
                assertSame(value,targets(graph,conversion,Relation.CONVERSION_SOURCE).getFirst());
                assertEquals(ComputedType.Kind.INT,known(graph,value).kind());
                assertEquals(ComputedType.Kind.DOUBLE,known(graph,conversion).kind());
                final var applications = new java.util.HashSet<DefaultApplication>();
                for (final var call : all) {
                    final var effective = graph.effectiveArguments(call).orElseThrow();
                    assertEquals(List.of(0,1),effective.slots().stream().map(EffectiveArguments.Slot::position).toList());
                    assertEquals(expected,effective.slots().stream().map(EffectiveArguments.Slot::type).toList());
                    for (int i = 0; i < 2; i++) {
                        if (i < call.arguments().size()) {
                            assertSame(call.arguments().get(i),assertInstanceOf(EffectiveArguments.Written.class,effective.slots().get(i)).source());
                        } else {
                            final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,effective.slots().get(i));
                            assertTrue(applications.add(slot.application()));
                            assertSame(f.parameters().get(i),slot.parameter());
                            assertSame(slot.parameter().defaultArgument().orElseThrow(),slot.source());
                            assertEquals(i == 1 ? Optional.of(conversion) : Optional.empty(),slot.conversion());
                        }
                    }
                }
                assertEquals(5,applications.size());
                assertEquals(List.of(f),targets(graph,all.getLast(),Relation.CALLS));
            }
        }
    }

    @Test
    void visiblePrefixSuppliesDefaultsWithoutSelectingALaterDefinitionOrForeignDeclaration() throws Exception {
        try (var parser = preparedParser()) {
            final var raw = parser.parse(PREFIX);
            final var fs = functions(raw,"f");
            final var prototype = fs.getFirst();
            final var sourceParameter = fs.get(1).parameters().getFirst();
            final var definition = fs.getLast();
            final var first = calls(raw,"f").getFirst();
            final var second = calls(raw,"f").getLast();
            final var type = signature(raw,prototype).parameters().getFirst();
            assertEquals(List.of(prototype,fs.get(1)),raw.callLookup(first).orElseThrow().candidates());
            assertTrue(raw.entityDefinition(raw.declarationEntity(prototype).orElseThrow()).orElseThrow() == definition);
            final var builder = raw.edit();
            complete(builder,first,prototype,1);
            application(builder,first,0,sourceParameter,type);
            complete(builder,second,prototype,1);
            application(builder,second,0,sourceParameter,type);
            for (final var graph : variants(builder.create())) {
                final var candidates = functions(graph,"f");
                final var a = graph.effectiveArguments(calls(graph,"f").getFirst()).orElseThrow();
                final var b = graph.effectiveArguments(calls(graph,"f").getLast()).orElseThrow();
                final var x = assertInstanceOf(EffectiveArguments.Defaulted.class,a.slots().getFirst());
                final var y = assertInstanceOf(EffectiveArguments.Defaulted.class,b.slots().getFirst());
                assertSame(candidates.getFirst(),a.target().orElseThrow());
                assertSame(candidates.getFirst(),b.target().orElseThrow());
                assertSame(candidates.get(1).parameters().getFirst(),x.parameter());
                assertSame(x.parameter(),y.parameter());
                assertSame(x.source(),y.source());
                assertNotSame(x.application(),y.application());
                assertTrue(candidates.getLast().bodyOptional().isPresent());
                assertTrue(targets(graph,calls(graph,"f").getFirst(),Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void absentExplicitUnprovenAndProvedEmptyAreDistinctAfterJson() throws Exception {
        try (var parser = preparedParser()) {
            final var raw = parser.parse("int empty(); int unknown(); int absent(); int g(){return empty()+unknown()+absent();}");
            final var empty = calls(raw,"empty").getFirst();
            final var unknown = calls(raw,"unknown").getFirst();
            final var builder = raw.edit();
            complete(builder,empty,functions(raw,"empty").getFirst(),0);
            builder.addProperty(unknown,Properties.EFFECTIVE_ARGUMENT_STATUS,UNPROVEN)
                .addProperty(unknown,Properties.EFFECTIVE_ARGUMENT_COUNT,0);
            for (final var graph : variants(builder.create())) {
                final var e = calls(graph,"empty").getFirst();
                final var u = calls(graph,"unknown").getFirst();
                final var a = calls(graph,"absent").getFirst();
                assertEquals(new EffectiveArguments(EffectiveArguments.Status.COMPLETE,
                    Optional.of(functions(graph,"empty").getFirst()),List.of()),graph.effectiveArguments(e).orElseThrow());
                assertEquals(new EffectiveArguments(EffectiveArguments.Status.UNPROVEN,Optional.empty(),List.of()),
                    graph.effectiveArguments(u).orElseThrow());
                assertTrue(graph.hasEffectiveArgumentFacts(e));
                assertTrue(graph.hasEffectiveArgumentFacts(u));
                assertFalse(graph.hasEffectiveArgumentFacts(a));
                assertTrue(graph.effectiveArguments(a).isEmpty());
            }
        }
    }

    @Test
    void invalidCountsPositionsOriginsTypesRangesAndSharedApplicationsAreRejected() throws Exception {
        try (var parser = preparedParser()) {
            final var raw = parser.parse(PREFIX);
            final var fs = functions(raw,"f");
            final var target = fs.getFirst();
            final var late = fs.getLast();
            final var p = fs.get(1).parameters().getFirst();
            final var foreign = functions(raw,"foreign").getFirst().parameters().getFirst();
            final var type = signature(raw,target).parameters().getFirst();
            final var first = calls(raw,"f").getFirst();
            final var second = calls(raw,"f").getLast();

            final var shared = complete(raw.edit(),first,target,1);
            final var app = application(shared,first,0,p,type);
            complete(shared,second,target,1);
            shared.addEdge(second,app,Relation.HAS_DEFAULT_APPLICATION);

            final var duplicate = complete(raw.edit(),first,target,1);
            application(duplicate,first,0,p,type);
            application(duplicate,first,0,p,type);

            final var wrongRange = complete(raw.edit(),first,target,1);
            final var rangeless = new DefaultApplication(null,0);
            attach(wrongRange,first,rangeless,p,p.defaultArgument().orElseThrow(),type);

            final var copied = complete(raw.edit(),first,target,1);
            final var clone = new IntegerLiteral(p.defaultArgument().orElseThrow().fragment().orElseThrow(),3);
            final var appCopy = new DefaultApplication(clone.fragment().orElseThrow(),0);
            attach(copied,first,appCopy,p,clone,type);

            final var wrongType = complete(raw.edit(),first,target,1);
            application(wrongType,first,0,p,new ComputedType(ComputedType.Kind.INT)); // same kind, wrong canonical identity
            final var wrongPosition = complete(raw.edit(),first,target,1);
            application(wrongPosition,first,1,p,type);
            final var wrongOwner = complete(raw.edit(),first,target,1);
            application(wrongOwner,first,0,foreign,type);
            final var lateTarget = complete(raw.edit(),first,late,1);
            application(lateTarget,first,0,p,type);
            final var wrongCount = complete(raw.edit(),first,target,0);
            final var fakeStatus = raw.edit().addProperty(first,Properties.EFFECTIVE_ARGUMENT_STATUS,"BAD")
                .addProperty(first,Properties.EFFECTIVE_ARGUMENT_COUNT,0);
            final var negative = raw.edit().addProperty(first,Properties.EFFECTIVE_ARGUMENT_STATUS,COMPLETE)
                .addProperty(first,Properties.EFFECTIVE_ARGUMENT_COUNT,-1);
            final var badUnproven = raw.edit().addProperty(first,Properties.EFFECTIVE_ARGUMENT_STATUS,UNPROVEN)
                .addProperty(first,Properties.EFFECTIVE_ARGUMENT_COUNT,0).addEdge(first,target,Relation.EFFECTIVE_TARGET);
            final var incomplete = raw.edit().addProperty(first,Properties.EFFECTIVE_ARGUMENT_STATUS,COMPLETE);
            final var mismatchCall = complete(raw.edit(),first,target,1);
            application(mismatchCall,first,0,p,type);
            mismatchCall.addEdge(first,late,Relation.CALLS);
            final var rawBuilders = List.of(shared,duplicate,wrongRange,copied,wrongType,wrongPosition,wrongOwner,
                lateTarget,wrongCount,fakeStatus,negative,badUnproven,incomplete,mismatchCall);
            for (final var builder : rawBuilders) {
                for (final var graph : variants(builder.create())) {
                    final var call = calls(graph,"f").getFirst();
                    assertTrue(graph.hasEffectiveArgumentFacts(call));
                    assertTrue(graph.effectiveArguments(call).isEmpty());
                }
            }
        }
    }

    @Test
    void malformedConversionGappedAndLatePrefixFactsCannotBecomeEffectiveDefaults() throws Exception {
        try (var parser = preparedParser()) {
            final var raw = parser.parse("double f(double a = 1); double g(){return f();}");
            final var f = functions(raw,"f").getFirst();
            final var p = f.parameters().getFirst();
            final var use = calls(raw,"f").getFirst();
            final var type = signature(raw,f).parameters().getFirst();
            final var noConv = complete(raw.edit(),use,f,1);
            application(noConv,use,0,p,type);

            final var fakeConv = complete(raw.edit(),use,f,1);
            final var app = application(fakeConv,use,0,p,type);
            final var conversion = new ImplicitConversion(null);
            fakeConv.addEdge(app,conversion,Relation.APPLICATION_CONVERSION);
            fakeConv.addEdge(conversion,p.defaultArgument().orElseThrow(),Relation.CONVERSION_SOURCE);
            fakeConv.addEdge(conversion,type,Relation.HAS_TYPE);
            for (final var invalid : List.of(noConv.create(),fakeConv.create())) {
                for (final var graph : variants(invalid)) assertTrue(graph.effectiveArguments(calls(graph,"f").getFirst()).isEmpty());
            }

            for (final String source : List.of("int f(int a=1,int b); int g(){return f();}",
                "int f(int); int g(){return f();} int f(int a=1);",
                "int f(int a=1); int f(int a=2); int g(){return f();}")) {
                final var graph = parser.parse(source);
                final var fs = functions(graph,"f");
                final var call = calls(graph,"f").getFirst();
                final var target = fs.getFirst();
                final var signature = signature(graph,target);
                final var p0 = fs.getLast().parameters().getFirst();
                final var builder = complete(graph.edit(),call,target,signature.parameters().size());
                application(builder,call,0,p0,signature.parameters().getFirst());
                for (final var variant : variants(builder.create())) {
                    assertTrue(variant.effectiveArguments(calls(variant,"f").getFirst()).isEmpty(),source);
                }
            }
        }
    }

    @Test
    void pointerHiddenAmbiguousAndInvalidDefaultNameNeverClaimCompleteness() throws Exception {
        try (var parser = preparedParser()) {
            final var raw = parser.parse("int f(int a=1); int (*p)(int)=&f; int g(){return p()+(*p)();}");
            final var target = functions(raw,"f").getFirst();
            final var type = signature(raw,target).parameters().getFirst();
            final var p = target.parameters().getFirst();
            final var named = calls(raw,"p").getFirst();
            final var builder = complete(raw.edit(),named,target,1);
            application(builder,named,0,p,type);
            final var expressionCall = raw.treeNodes().stream().filter(ExpressionCall.class::isInstance)
                .map(ExpressionCall.class::cast).findFirst().orElseThrow();
            builder.addProperty(expressionCall,Properties.EFFECTIVE_ARGUMENT_STATUS,COMPLETE)
                .addProperty(expressionCall,Properties.EFFECTIVE_ARGUMENT_COUNT,1)
                .addEdge(expressionCall,target,Relation.EFFECTIVE_TARGET);
            final var source = p.defaultArgument().orElseThrow();
            final var app = new DefaultApplication(source.fragment().orElseThrow(),0);
            builder.addEdge(expressionCall,app,Relation.HAS_DEFAULT_APPLICATION)
                .addEdge(app,p,Relation.APPLICATION_PARAMETER)
                .addEdge(app,source,Relation.APPLICATION_EXPRESSION).addEdge(app,type,Relation.HAS_TYPE);
            for (final var graph : variants(builder.create())) {
                final var indirect = graph.treeNodes().stream().filter(ExpressionCall.class::isInstance)
                    .map(ExpressionCall.class::cast).findFirst().orElseThrow();
                assertTrue(graph.effectiveArguments(calls(graph,"p").getFirst()).isEmpty());
                assertTrue(graph.effectiveArguments(indirect).isEmpty());
            }
            final var overload = parser.parse("int f(int); int f(int,int=1); int g(){return f(1);}");
            final var two = functions(overload,"f").getLast();
            final var use = calls(overload,"f").getFirst();
            final var overlap = complete(overload.edit(),use,two,2);
            application(overlap,use,1,two.parameters().getLast(),signature(overload,two).parameters().getLast());
            for (final var graph : variants(overlap.create())) assertTrue(graph.effectiveArguments(calls(graph,"f").getFirst()).isEmpty());

            final var invalid = parser.parse("int x; int f(int x,int a=x); int g(){return f(2);}");
            final var f = functions(invalid,"f").getFirst();
            final var parameter = f.parameters().getLast();
            final var call = calls(invalid,"f").getFirst();
            final var value = parameter.defaultArgument().orElseThrow();
            assertTrue(invalid.property(value,Properties.INVALID_DEFAULT_NAME).orElse(false));
            final var claimed = complete(invalid.edit(),call,f,2);
            // A forged value type does not erase the prior semantic invalid marker.
            final var intType = signature(invalid,f).parameters().getLast();
            claimed.addEdge(value,intType,Relation.HAS_TYPE);
            application(claimed,call,1,parameter,intType);
            for (final var graph : variants(claimed.create())) assertTrue(graph.effectiveArguments(calls(graph,"f").getFirst()).isEmpty());
        }
    }

    @Test
    void optionalAvailabilityProductAndItsContradictionsAreDistinguishedFromPurePrefixProof() throws Exception {
        final String source = "int f(int a=1); int g(){return f();}";
        final var config = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE,AnalysisResult.CALL_LOOKUP,AnalysisResult.DECLARATION_ENTITIES).build();
        try (var parser = new Parser(config)) {
            final var raw = parser.parse(source);
            final var f = functions(raw,"f").getFirst();
            final var call = calls(raw,"f").getFirst();
            final var p = f.parameters().getFirst();
            final var type = signature(raw,f).parameters().getFirst();
            assertFalse(raw.hasDefaultArgumentFacts(f));
            assertTrue(raw.hasCallLookupFacts(call));
            final var model = complete(raw.edit(),call,f,1);
            application(model,call,0,p,type);
            final var valid = model.create();
            assertTrue(valid.effectiveArguments(call).isPresent());
            assertFalse(valid.hasDefaultArgumentFacts(f)); // A query never publishes availability.
            for (final String status : List.of(COMPLETE,UNPROVEN)) {
                final var bad = valid.edit().addProperty(f,Properties.DEFAULT_ARGUMENT_STATUS,status)
                    .addProperty(f,Properties.DEFAULT_ARGUMENT_COUNT,0).create();
                for (final var graph : variants(bad)) {
                    assertTrue(graph.hasDefaultArgumentFacts(functions(graph,"f").getFirst()));
                    assertTrue(graph.effectiveArguments(calls(graph,"f").getFirst()).isEmpty());
                }
            }
        }
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            final var raw = parser.parse(source);
            final var f = functions(raw,"f").getFirst();
            final var call = calls(raw,"f").getFirst();
            assertFalse(raw.hasCallLookupFacts(call));
            final var builder = complete(raw.edit(),call,f,1);
            application(builder,call,0,f.parameters().getFirst(),signature(raw,f).parameters().getFirst());
            for (final var graph : variants(builder.create())) {
                assertTrue(graph.effectiveArguments(calls(graph,"f").getFirst()).isEmpty());
            }
        }
    }

    private static Parser preparedParser() {
        return new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE,AnalysisResult.CALL_LOOKUP,AnalysisResult.DECLARATION_ENTITIES,
                AnalysisResult.DEFAULT_ARGUMENTS,AnalysisResult.CFG,AnalysisResult.DIAGNOSTICS,AnalysisResult.CONSTANTS)
            .build());
    }

    private static Graph.Builder complete(final Graph.Builder builder, final NamedCall call, final Function target, final int count) {
        return builder.addProperty(call,Properties.EFFECTIVE_ARGUMENT_STATUS,COMPLETE)
            .addProperty(call,Properties.EFFECTIVE_ARGUMENT_COUNT,count).addEdge(call,target,Relation.EFFECTIVE_TARGET);
    }

    private static DefaultApplication application(final Graph.Builder builder, final NamedCall call,
                                                  final int position, final Parameter parameter, final ComputedType type) {
        final var source = parameter.defaultArgument().orElseThrow();
        final var application = new DefaultApplication(source.fragment().orElse(null),position);
        attach(builder,call,application,parameter,source,type);
        return application;
    }

    private static void attach(final Graph.Builder builder, final NamedCall call, final DefaultApplication application,
                               final Parameter parameter, final Expression source, final ComputedType type) {
        builder.addEdge(call,application,Relation.HAS_DEFAULT_APPLICATION)
            .addEdge(application,parameter,Relation.APPLICATION_PARAMETER)
            .addEdge(application,source,Relation.APPLICATION_EXPRESSION)
            .addEdge(application,type,Relation.HAS_TYPE);
    }

    private static FunctionSignature signature(final Graph graph, final Function function) {
        return graph.functionSignature(graph.functionType(function).orElseThrow()).orElseThrow();
    }

    private static ComputedType known(final Graph graph, final Node node) {
        return assertInstanceOf(ComputedType.class,targets(graph,node,Relation.HAS_TYPE).getFirst());
    }

    private static List<Function> functions(final Graph graph, final String name) {
        return ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals(name)).toList();
    }

    private static List<NamedCall> calls(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(c -> c.name().equals(name)).sorted(Comparator.comparingInt(c -> c.fragment().orElseThrow().begin().offset())).toList();
    }

    private static List<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(e -> e.relation() == relation).map(Edge::node).toList();
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
}
