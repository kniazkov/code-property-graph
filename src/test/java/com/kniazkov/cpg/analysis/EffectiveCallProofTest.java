/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.EffectiveArgumentPlan;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.DefaultApplication;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;

class EffectiveCallProofTest {
    @Test
    void exactGoatPlanIsImmutableAndDoesNotPublishAnyApplication() throws Exception {
        final var path = Path.of("src/test/resources/fixtures/cpp/03/functions/effective-default-arguments.cpp");
        final var text = Files.readString(path);
        assertEquals("int next(); int f(int x = next()); int g() { return f() + f(2); }\n",text);
        try (var parser = preparedParser()) {
            final var selected = parser.parse(new StringSource(path.toString(),text));
            final var writtenCall = calls(selected,"f").getLast();
            final var target = new ExactCallResolver(selected,true).resolve(writtenCall,e -> type(selected,e)).orElseThrow();
            assertSame(functions(selected,"f").getFirst(),target);
            final var prepared = selected.edit().addEdge(writtenCall,target,Relation.CALLS)
                .addEdge(writtenCall,type(selected,target),Relation.HAS_TYPE).create();
            for (final var graph : variants(prepared)) {
                final var before = GraphSerializer.serialize(graph);
                final var f = functions(graph,"f").getFirst();
                final var calls = calls(graph,"f");
                final var proof = new EffectiveCallProof(graph);
                final var omitted = complete(graph,proof,calls.getFirst());
                final var written = complete(graph,proof,calls.getLast());
                assertTrue(omitted.affected());
                assertTrue(written.affected());
                assertSame(f,omitted.target().orElseThrow());
                assertSame(f,omitted.latest().orElseThrow());
                final var slot = assertInstanceOf(EffectiveArgumentPlan.Defaulted.class,omitted.slots().getFirst());
                final var explicit = assertInstanceOf(EffectiveArgumentPlan.Written.class,written.slots().getFirst());
                assertSame(f.parameters().getFirst(),slot.parameter());
                assertSame(slot.parameter().defaultArgument().orElseThrow(),slot.source());
                assertSame(slot.parameter(),graph.parent(slot.source()).orElseThrow());
                assertSame(calls.getLast().arguments().getFirst(),explicit.source());
                assertSame(slot.type(),explicit.type());
                assertEquals(0,slot.position());
                assertTrue(slot.conversion().isEmpty());
                assertThrows(UnsupportedOperationException.class,() -> omitted.slots().clear());
                assertEquals(List.of(0,1),calls.stream().map(c -> c.arguments().size()).toList());
                assertTrue(targets(graph,calls.getFirst(),Relation.CALLS).isEmpty());
                assertEquals(List.of(f),targets(graph,calls.getLast(),Relation.CALLS));
                assertTrue(graph.nodes().stream().noneMatch(DefaultApplication.class::isInstance));
                assertTrue(calls.stream().noneMatch(graph::hasEffectiveArgumentFacts));
                assertEquals(before,GraphSerializer.serialize(graph));
            }
        }
    }

    @Test
    void latestVisiblePrefixAndRepresentativeRemainIndependentOfLaterDefinition() throws Exception {
        final String source = "int f(int); int f(int=3); int f(int); "
            + "int run(){return f()+f();} int f(int x){return x;} int after(){return f();}";
        try (var parser = preparedParser()) {
            for (final var graph : variants(parser.parse(source))) {
                final var fs = functions(graph,"f");
                final var calls = calls(graph,"f");
                for (int index = 0; index < calls.size(); index++) {
                    final var plan = complete(graph,new EffectiveCallProof(graph),calls.get(index));
                    assertSame(index < 2 ? fs.getFirst() : fs.getLast(),plan.target().orElseThrow());
                    assertSame(index < 2 ? fs.get(2) : fs.getLast(),plan.latest().orElseThrow());
                    final var slot = assertInstanceOf(EffectiveArgumentPlan.Defaulted.class,plan.slots().getFirst());
                    assertSame(fs.get(1).parameters().getFirst(),slot.parameter());
                    assertSame(slot.parameter().defaultArgument().orElseThrow(),slot.source());
                }
                assertTrue(calls.stream().noneMatch(graph::hasEffectiveArgumentFacts));
                assertTrue(calls.stream().allMatch(c -> targets(graph,c,Relation.CALLS).isEmpty()));
            }
        }
    }

    @Test
    void inFlightWrittenTypeMayBeSuppliedButCannotOverrideContradictoryImportedType() throws Exception {
        try (var parser = preparedParser()) {
            final var raw = parser.parse("int f(int a,int b=2); int run(){return f(1);}");
            final var call = calls(raw,"f").getFirst();
            final var arg = call.arguments().getFirst();
            final var integer = type(raw,arg);
            final var prepared = copyWithout(raw,(node,edge) -> node == arg && edge.relation() == Relation.HAS_TYPE);
            assertNull(type(prepared,arg));
            final var proof = new EffectiveCallProof(prepared);
            final var plan = proof.inspect(call,expression -> expression == arg ? integer : type(prepared,expression));
            assertEquals(EffectiveArguments.Status.COMPLETE,plan.status());
            assertEquals(List.of(0,1),plan.slots().stream().map(EffectiveArgumentPlan.Slot::position).toList());
            assertSame(arg,assertInstanceOf(EffectiveArgumentPlan.Written.class,plan.slots().getFirst()).source());
            assertSame(integer,plan.slots().getLast().type());
            assertNull(type(prepared,arg)); // Callback is not graph publication.
            unknown(proof.inspect(call,expression -> null),true);
            unknown(proof.inspect(call,expression -> new ComputedType(ComputedType.Kind.INT)),true);
            final var contradictory = raw.edit().addEdge(arg,new ComputedType(ComputedType.Kind.DOUBLE),Relation.HAS_TYPE).create();
            unknown(new EffectiveCallProof(contradictory).inspect(call,expression -> integer),true);
        }
    }

    @Test
    void onlyExistingProvedScalarAndDirectAddressConversionsCanCompleteASlot() throws Exception {
        final String source = "int global; int next(); double f(double x=next()); void address(const int *p=&global);"
            + "double run(){address(); return f();}";
        try (var parser = preparedParser()) {
            for (final var graph : variants(parser.parse(source))) {
                for (final var name : List.of("f","address")) {
                    final var p = functions(graph,name).getFirst().parameters().getFirst();
                    final var plan = complete(graph,new EffectiveCallProof(graph),calls(graph,name).getFirst());
                    final var slot = assertInstanceOf(EffectiveArgumentPlan.Defaulted.class,plan.slots().getFirst());
                    assertSame(p,slot.parameter());
                    assertSame(p.defaultArgument().orElseThrow(),slot.source());
                    assertSame(targets(graph,p,Relation.HAS_CONVERSION).getFirst(),slot.conversion().orElseThrow());
                    assertSame(type(graph,p),slot.type());
                    assertNotSame(type(graph,slot.source()),slot.type());
                    assertTrue(graph.parent(slot.conversion().orElseThrow()).isEmpty());
                }
            }
        }
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALLS).build())) {
            final var graph = parser.parse(source);
            for (final var name : List.of("f","address")) {
                unknown(new EffectiveCallProof(graph).inspect(calls(graph,name).getFirst(),e -> type(graph,e)),true);
                assertTrue(targets(graph,functions(graph,name).getFirst().parameters().getFirst(),Relation.HAS_CONVERSION).isEmpty());
            }
        }
        try (var parser = preparedParser()) {
            final var raw = parser.parse("char f(char x=1); char run(){return f();}");
            final var p = functions(raw,"f").getFirst().parameters().getFirst();
            final var value = p.defaultArgument().orElseThrow();
            assertTrue(targets(raw,p,Relation.HAS_CONVERSION).isEmpty());
            final var invented = new ImplicitConversion(value.fragment().orElseThrow());
            final var imported = raw.edit().addEdge(p,invented,Relation.HAS_CONVERSION)
                .addEdge(invented,value,Relation.CONVERSION_SOURCE).addEdge(invented,type(raw,p),Relation.HAS_TYPE).create();
            for (final var graph : variants(imported)) {
                final var call = calls(graph,"f").getFirst();
                // A structurally plausible conversion is not the existing C++ proof.
                unknown(new EffectiveCallProof(graph).inspect(call,e -> type(graph,e)),true);
            }
        }
    }

    @Test
    void classValueIdentityIsNotAProvedDefaultCopyConstruction() throws Exception {
        final String source = "class Widget {}; Widget global; int f(Widget x=global); int run(){return f();}";
        try (var parser = preparedParser()) {
            for (final var graph : variants(parser.parse(source))) {
                final var p = functions(graph,"f").getFirst().parameters().getFirst();
                final var call = calls(graph,"f").getFirst();
                assertEquals(ComputedType.Kind.CLASS,type(graph,p).kind());
                assertSame(type(graph,p),type(graph,p.defaultArgument().orElseThrow()));
                final var structural = graph.planEffectiveArguments(call,e -> type(graph,e));
                assertEquals(EffectiveArguments.Status.COMPLETE,structural.status());
                assertTrue(structural.affected());
                unknown(new EffectiveCallProof(graph).inspect(call,e -> type(graph,e)),true);
                assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void lateHiddenUnknownInvalidNestedAndForeignDefaultsCannotComplete() throws Exception {
        final String source = "int late(int); int early(){return late();} int late(int=1);"
            + "int hidden(int=1); int body(){int hidden; return hidden();}"
            + "int missing(int=unknown); int m(){return missing();}"
            + "int bad(int a=1,int b); int b(){return bad();}"
            + "int inner(int=1); int outer(int=inner()); int o(){return outer();}"
            + "int ref(int &x=global); int r(){return ref();}";
        try (var parser = preparedParser()) {
            for (final var graph : variants(parser.parse(source))) {
                final var proof = new EffectiveCallProof(graph);
                for (final var name : List.of("late","hidden","missing","bad","outer","ref")) {
                    final var call = calls(graph,name).getFirst();
                    unknown(proof.inspect(call,e -> type(graph,e)),!List.of("late","hidden").contains(name));
                }
                final var stored = calls(graph,"inner").getFirst();
                unknown(proof.inspect(stored,e -> type(graph,e)),true);
            }
            for (final var graph : variants(parser.parseProject(List.of(
                new StringSource("a.cpp","int f(int=1);"),
                new StringSource("b.cpp","int f(int); int run(){return f();}"))))) {
                final var call = calls(graph,"f").getFirst();
                unknown(new EffectiveCallProof(graph).inspect(call,e -> type(graph,e)),false);
            }
        }
    }

    @Test
    void importedLookupEntityAvailabilityAndConversionContradictionsNeverProveAPlan() throws Exception {
        try (var parser = preparedParser()) {
            final var raw = parser.parse("int next(); int f(int); int f(int=next()); int run(){return f();} int f(int x){return x;}");
            final var call = calls(raw,"f").getFirst();
            final var fs = functions(raw,"f");
            final var p = fs.get(1).parameters().getFirst();
            final var source = p.defaultArgument().orElseThrow();
            final var badEntity = raw.edit().addEdge(fs.getFirst(),
                new com.kniazkov.cpg.tree.DeclarationEntity("f",com.kniazkov.cpg.tree.DeclarationEntity.Kind.FUNCTION),Relation.HAS_ENTITY).create();
            final var badLookup = raw.edit().addEdge(call,fs.getLast(),Relation.CALL_CANDIDATE).create();
            final var badTarget = raw.edit().addEdge(call,fs.getLast(),Relation.CALLS).create();
            final var badBinding = raw.edit().addEdge(source,fs.getFirst(),Relation.DEFAULT_CALL_TARGET).create();
            final var badApplication = raw.edit().addProperty(call,Properties.EFFECTIVE_ARGUMENT_STATUS,"COMPLETE").create();
            final var noAvailability = copyWithout(raw,(node,edge) -> node == fs.get(1) && edge.relation()==Relation.AVAILABLE_DEFAULT);
            for (final var malformed : List.of(badEntity,badLookup,badTarget,badBinding,badApplication,noAvailability)) {
                for (final var graph : variants(malformed)) {
                    final var actual = calls(graph,"f").getFirst();
                    unknown(new EffectiveCallProof(graph).inspect(actual,e -> type(graph,e)),true);
                }
            }
        }
    }

    @Test
    void onlyPotentiallyViableVisibleLongerDefaultCandidatesRaiseRisk() throws Exception {
        record Case(String source, boolean risk) { }
        final var cases = List.of(
            new Case("int f(int); int f(int,int=1); int run(){return f(1);}",true),
            new Case("int f(int); int f(int,int); int run(){return f(1);}",false),
            new Case("int f(int); int f(int,int=1); int f(int,int); int run(){return f(1);}",true),
            new Case("int f(int); int f(int,int); int run(){return f(1);} int f(int,int=1);",false),
            new Case("int f(int); int f(int,int,int=1); int run(){return f(1);}",false),
            new Case("int f(int); int f(double,int=1); int run(){return f(1);}",true),
            new Case("int f(int); int f(int,int=1); int f(int,int=2); int run(){return f(1);}",true),
            new Case("int f(int); int f(int,int=1); int run(){int f(int); return f(1);}",false));
        try (var parser = preparedParser()) {
            for (final var value : cases) {
                for (final var graph : variants(parser.parse(value.source()))) {
                    final var call = calls(graph,"f").getFirst();
                    final var visible = graph.callLookup(call).orElseThrow().candidates();
                    final var selected = visible.stream().filter(f -> f.parameters().size()==1).findFirst().orElseThrow();
                    final var before = GraphSerializer.serialize(graph);
                    assertEquals(value.risk(),new EffectiveCallProof(graph).competingDefaultRisk(call,selected),value.source());
                    // The old exact resolver still chooses written arity in
                    // these controls. Public selection consumes the new guard separately.
                    assertSame(selected,new ExactCallResolver(graph,true).resolve(call,e -> type(graph,e)).orElseThrow());
                    assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                    assertFalse(graph.hasEffectiveArgumentFacts(call));
                    assertEquals(before,GraphSerializer.serialize(graph));
                }
            }
        }
    }

    private static Parser preparedParser() {
        return new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE,AnalysisResult.CALL_LOOKUP,AnalysisResult.DECLARATION_ENTITIES,
                AnalysisResult.DEFAULT_ARGUMENTS,AnalysisResult.CFG,AnalysisResult.DIAGNOSTICS,AnalysisResult.CONSTANTS)
            .build());
    }

    private static EffectiveArgumentPlan complete(final Graph graph,final EffectiveCallProof proof,final NamedCall call) {
        final var result = proof.inspect(call,e -> type(graph,e));
        assertEquals(EffectiveArguments.Status.COMPLETE,result.status(),call.name());
        assertEquals(result,graph.planEffectiveArguments(call,e -> type(graph,e)));
        assertTrue(result.target().isPresent());
        assertTrue(result.latest().isPresent());
        return result;
    }

    private static void unknown(final EffectiveArgumentPlan plan, final boolean affected) {
        assertEquals(EffectiveArguments.Status.UNPROVEN,plan.status());
        assertEquals(affected,plan.affected());
        assertTrue(plan.target().isEmpty());
        assertTrue(plan.latest().isEmpty());
        assertTrue(plan.slots().isEmpty());
    }

    private static List<Graph> variants(final Graph raw) throws Exception {
        return List.of(raw,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(raw)));
    }

    private static List<Function> functions(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name)).sorted(Comparator.comparingInt(f -> f.fragment().orElseThrow().begin().offset())).toList();
    }

    private static List<NamedCall> calls(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(c -> c.name().equals(name)).sorted(Comparator.comparingInt(c -> c.fragment().orElseThrow().begin().offset())).toList();
    }

    private static List<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation()==relation).map(Edge::node).toList();
    }

    private static ComputedType type(final Graph graph,final Node node) {
        return InitializerConversionPass.knownType(graph,node);
    }

    private static Graph copyWithout(final Graph raw,final BiPredicate<Node,Edge> reject) {
        final var builder = Graph.builder().setRoot(raw.root());
        for (final Node node : raw.nodes()) {
            for (final var edge : raw.edges(node)) if (!reject.test(node,edge)) builder.addEdge(node,edge);
            raw.properties(node).forEach((key,value) -> {
                if (!node.type().properties().contains(key)) copyProperty(builder,node,key,value);
            });
        }
        return builder.create(List.copyOf(raw.nodes()));
    }

    private static <T> void copyProperty(final Graph.Builder builder,final Node node,final Property<T> key,final Object value) {
        builder.addProperty(node,key,key.valueType().cast(value));
    }
}
