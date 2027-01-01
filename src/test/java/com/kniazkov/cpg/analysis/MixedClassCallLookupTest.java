/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class MixedClassCallLookupTest {
    private static final String GOAT="struct Tag {}; int Tag(int); struct Tag *p; int f(){return Tag(3);}\n";

    @Test
    void exactGoatProvesActualFunctionAndRetainsClassPointerIdentity() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final var unit=(TranslationUnit)graph.root();
                final var target=function(graph,"Tag");
                final var call=returned(graph,"f");
                final var lookup=lookup(graph,call,CallLookupResult.Status.FOUND);
                final var clazz=unit.classes().getFirst();
                final var p=object(graph,"p");
                assertEquals("Tag(3)",text(GOAT,call));
                assertEquals(GOAT.lastIndexOf("Tag"),call.fragment().orElseThrow().begin().offset());
                assertEquals(List.of(target),lookup.candidates());
                assertSame(graph.scope(unit).orElseThrow(),lookup.scope().orElseThrow());
                assertEquals(List.of(target),targets(graph,call,Relation.CALL_CANDIDATE));
                assertEquals(List.of(target),targets(graph,call,Relation.CALLS));
                assertSame(type(graph,target),type(graph,call));
                assertTrue(targets(graph,call,Relation.REFERS_TO).isEmpty());
                assertEquals(List.of(clazz),targets(graph,base(graph,p),Relation.REFERS_TO));
                assertEquals(List.of(type(graph,clazz)),targets(graph,type(graph,p),Relation.TYPE_ELEMENT));
                assertEquals(List.of(clazz),targets(graph,type(graph,clazz),Relation.TYPE_DECLARATION));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void singleActualDefinitionUsesExistingDirectExecutionPath() throws Exception {
        final String source="struct Tag{}; int Tag(int x){return x+1;} struct Tag* p; int f(){return Tag(3);}";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var target=function(graph,"Tag");
                final var call=returned(graph,"f");
                assertEquals(List.of(target),lookup(graph,call,CallLookupResult.Status.FOUND).candidates());
                assertEquals(List.of(target),targets(graph,call,Relation.CALLS));
                assertSame(type(graph,target),type(graph,call));
                final var parameter=target.parameters().getFirst();
                final var returned=assertInstanceOf(Return.class,target.body().statements().getLast());
                final var expression=assertInstanceOf(BinaryOperator.class,returned.expression().orElseThrow());
                final var read=assertInstanceOf(Variable.class,expression.left());
                final var argument=call.arguments().getFirst();
                assertEquals(List.of(read),targets(graph,parameter,Relation.DFG_READ));
                final var argumentFlow=assertInstanceOf(DataFlowOccurrence.class,
                    targets(graph,argument,Relation.DFG_ARGUMENT).getFirst());
                assertEquals(List.of(parameter),targets(graph,argumentFlow,Relation.FLOW_ORIGIN));
                assertEquals(List.of(call),targets(graph,argumentFlow,Relation.FLOW_CALL));
                final var returnFlow=assertInstanceOf(DataFlowOccurrence.class,
                    targets(graph,argumentFlow,Relation.DFG_RETURN).getFirst());
                assertEquals(List.of(returned),targets(graph,returnFlow,Relation.FLOW_ORIGIN));
                assertEquals(List.of(call),targets(graph,returnFlow,Relation.FLOW_CALL));
                assertEquals(List.of(call),targets(graph,returnFlow,Relation.DFG_RETURN));
                assertEquals(List.of(returnFlow),targets(graph,argument,Relation.DFG_RETURN));
                assertEquals(List.of(returnFlow),targets(graph,expression.right(),Relation.DFG_RETURN));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void reverseOrderAndLaterDeclarationsDoNotChangeEarlierLookup() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse("int Tag(); int before(){return Tag();} struct Tag{}; struct Tag* p; int after(){return Tag();}"))) {
                final var target=function(graph,"Tag");
                for(final String name:List.of("before","after")) {
                    final var call=returned(graph,name);
                    assertEquals(List.of(target),lookup(graph,call,CallLookupResult.Status.FOUND).candidates());
                    assertEquals(List.of(target),targets(graph,call,Relation.CALLS));
                }
            }
            for(final Graph graph:variants(parser.parse("struct Tag{}; int before(){return Tag();} int Tag(); int after(){return Tag();}"))) {
                final var before=returned(graph,"before");
                assertTrue(lookup(graph,before,CallLookupResult.Status.HIDDEN).candidates().isEmpty());
                assertTrue(targets(graph,before,Relation.CALLS).isEmpty());
                assertEquals(List.of(function(graph,"Tag")),lookup(graph,returned(graph,"after"),CallLookupResult.Status.FOUND).candidates());
            }
        }
    }

    @Test
    void completeVisibleOverloadOccurrencesAreNotCollapsedIntoGuessedEntities() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final String source="struct Tag{}; int Tag(int); int Tag(double); int early(){return Tag(3);} int Tag(int x){return x;} int both(){return Tag(4);} int unknown(){return Tag(missing());}";
            for(final Graph graph:variants(parser.parse(source))) {
                final var written=functions(graph,"Tag");
                final var early=returned(graph,"early");
                assertEquals(written.subList(0,2),lookup(graph,early,CallLookupResult.Status.FOUND).candidates());
                assertEquals(List.of(written.getFirst()),targets(graph,early,Relation.CALLS));
                final var both=returned(graph,"both");
                assertEquals(written,lookup(graph,both,CallLookupResult.Status.FOUND).candidates());
                assertTrue(targets(graph,both,Relation.CALLS).isEmpty());
                assertTrue(written.stream().allMatch(fn->graph.declarationEntity(fn).isEmpty()));
                final var unknown=returned(graph,"unknown");
                assertEquals(written,lookup(graph,unknown,CallLookupResult.Status.FOUND).candidates());
                assertTrue(targets(graph,unknown,Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void genuineObjectCloserShadowUnknownAndIncompatibleClassAreNeverFilteredAsClass() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of(
                "struct Tag{}; int Tag(int); int f(){int Tag;return Tag(1);}",
                "struct Tag{}; int Tag(int); int f(){typedef int Tag;return Tag(1);}",
                "struct Tag{}; int Tag(int); int f(){Unknown*Tag;return Tag(1);}",
                "struct Tag; union Tag; int Tag(int); int f(){return Tag(1);}",
                "struct Tag{}; int (*Tag)(int); int f(){return Tag(1);}",
                "int Tag(int); int f(){struct Tag{};return Tag(1);}")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var call=returned(graph,"f");
                    final var proof=graph.callLookup(call).orElseThrow();
                    assertTrue(proof.candidates().isEmpty(),source);
                    assertNotEquals(CallLookupResult.Status.FOUND,proof.status(),source);
                    assertTrue(targets(graph,call,Relation.CALLS).isEmpty(),source);
                    if(source.contains("(*Tag)"))
                        assertEquals(List.of(object(graph,"Tag")),targets(graph,call,Relation.REFERS_TO));
                }
            }
        }
    }

    @Test
    void actualObjectAndHeaderIntroducedClassRemainCompatibleHiddenTypes() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("int Tag(int); struct Tag* p; int f(){return Tag(3);}",
                "int Tag(int); void marker(class Tag*); int f(){return Tag(3);}")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var target=function(graph,"Tag");
                    final var call=returned(graph,"f");
                    assertEquals(List.of(target),lookup(graph,call,CallLookupResult.Status.FOUND).candidates());
                    assertEquals(List.of(target),targets(graph,call,Relation.CALLS));
                    final var anchor=graph.identifierDeclarationClaims().getFirst();
                    assertEquals("Tag",anchor.name());
                    assertTrue(ClassNameIndex.verifiedIntroducedOccurrence(graph,anchor));
                    assertEquals(List.of(anchor),targets(graph,type(graph,anchor),Relation.TYPE_DECLARATION));
                    assertTrue(targets(graph,anchor,Relation.REFERS_TO).isEmpty());
                }
            }
        }
    }

    @Test
    void lookupOnlyAndReadbackHaveNoTypeSelectionOrFlowPrerequisites() throws Exception {
        try(var selected=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALL_LOOKUP).build());
            var types=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            for(final Graph graph:variants(selected.parse(GOAT))) {
                final var call=returned(graph,"f");
                assertEquals(List.of(function(graph,"Tag")),lookup(graph,call,CallLookupResult.Status.FOUND).candidates());
                assertTrue(graph.nodes().stream().noneMatch(ComputedType.class::isInstance));
                assertTrue(graph.nodes().stream().flatMap(n->graph.edges(n).stream()).noneMatch(e->
                    e.relation()==Relation.REFERS_TO || e.relation()==Relation.CALLS || e.relation().isDataFlow()
                        || e.relation().name().startsWith("CFG_") || e.relation()==Relation.HAS_TYPE));
            }
            for(final Graph graph:variants(types.parse(GOAT))) {
                assertFalse(graph.hasCallLookupFacts(returned(graph,"f")));
                assertTrue(targets(graph,returned(graph,"f"),Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void importedFoundRequiresActualFullClassAndFunctionInventoryNotStatusOrCount() throws Exception {
        final String source="struct Tag{}; int Tag(int); int Tag(double); int f(){return Tag(3);}";
        try(var parser=typesParser();var workers=Executors.newSingleThreadExecutor()) {
            final Graph raw=parser.parse(source);
            final var call=returned(raw,"f");
            final var scope=raw.scope(raw.root()).orElseThrow();
            final var functions=functions(raw,"Tag");
            final var clazz=((TranslationUnit)raw.root()).classes().getFirst();
            final var valid=record(raw,call,scope,functions);
            for(final Graph graph:variants(valid)) {
                final var use=returned(graph,"f");
                assertEquals(functions(graph,"Tag"),lookup(graph,use,CallLookupResult.Status.FOUND).candidates());
            }
            for(final Graph malformed:List.of(record(raw,call,scope,List.of(functions.getFirst())),
                record(omit(raw,List.of(clazz)),call,scope,functions),
                record(omit(raw,List.of(functions.getLast())),call,scope,List.of(functions.getFirst())),
                record(raw.edit().addEdge(new Scope(null),clazz,Relation.DECLARES).create(),call,scope,functions),
                record(omit(raw,List.of(clazz)).edit().addEdge(call,new Scope(null),Relation.HAS_SCOPE).create(),call,scope,functions),
                record(omit(raw,List.of(clazz)).edit().addEdge(raw.root(),new Scope(null),Relation.HAS_SCOPE).create(),call,scope,functions))) {
                reject(malformed,"f",workers);
            }
            final var historical=raw.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"HIDDEN")
                .addProperty(call,Properties.CALL_CANDIDATE_COUNT,0).addEdge(call,scope,Relation.CALL_LOOKUP_SCOPE).create();
            for(final Graph graph:variants(historical)) {
                final var use=returned(graph,"f");
                assertEquals(CallLookupResult.Status.HIDDEN,graph.callLookup(use).orElseThrow().status());
                final var checked=GraphPassGroup.run(graph,List.of(new CallLookupPass(),new ExpressionTypePass(null,true,true)),workers);
                assertTrue(targets(checked,use,Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void importedFoundCannotOmitCloserValueAliasOrWholeMixedBucket() throws Exception {
        try(var parser=typesParser();var workers=Executors.newSingleThreadExecutor()) {
            for(final String source:List.of(
                "struct Tag{}; int Tag(int); int f(){int Tag;return Tag(1);}",
                "struct Tag{}; int Tag(int); int f(){typedef int Tag;return Tag(1);}",
                "int Tag(int); int f(){struct Tag{}; int Tag;return Tag(1);}")) {
                final var raw=parser.parse(source);
                final var call=returned(raw,"f");
                final var scope=raw.scope(raw.root()).orElseThrow();
                final var fn=function(raw,"Tag");
                final var local=raw.treeNodes().stream().filter(n->(n instanceof Declarator || n instanceof CppClass)
                    && n.property(Properties.NAME).filter("Tag"::equals).isPresent()
                    && !raw.incoming(n,Relation.DECLARES).contains(scope)).toList();
                assertFalse(local.isEmpty());
                reject(record(omit(raw,local),call,scope,List.of(fn)),"f",workers);
            }
            final var project=parser.parseProject(List.of(new StringSource("a.cpp",GOAT),
                new StringSource("b.cpp","struct Tag{};")));
            final var units=((Project)project.root()).translationUnits();
            final var call=returned(project,"f");
            final var owner=project.scope(units.getFirst()).orElseThrow();
            final var foreign=project.edit().addEdge(owner,units.getLast().classes().getFirst(),Relation.DECLARES).create();
            reject(record(foreign,call,owner,List.of(function(project,"Tag"))),"f",workers);
        }
    }

    @Test
    void malformedClassOrderAndMissingEarlierIntroductionRejectForgedFound() throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            final var raw=parser.parse(GOAT);
            final var clazz=((TranslationUnit)raw.root()).classes().getFirst();
            final var fn=function(raw,"Tag");
            final int duplicate=fn.property(Properties.TOKEN_ORDINAL).orElseThrow();
            for(final NameOrder order:List.of(NameOrder.ABSENT,new NameOrder(duplicate,duplicate+1))) {
                final var replacement=new CppClass(clazz.fragment().orElseThrow(),clazz.name(),clazz.members(),order,
                    clazz.key(),clazz.isDefinition());
                final Graph changed=GraphTreeReplacer.replace(raw,Map.of(clazz,replacement)).orElseThrow();
                final Graph indexed=GraphPassGroup.run(GraphPassGroup.run(changed,List.of(new ScopePass()),workers),
                    List.of(new DeclarationPass(false)),workers);
                reject(record(indexed,returned(indexed,"f"),indexed.scope(indexed.root()).orElseThrow(),
                    List.of(function(indexed,"Tag"))),"f",workers);
            }
            for(final String source:List.of("int Tag(int); struct Tag* p; struct Tag{}; int f(){return Tag(1);}",
                "int Tag(int); void marker(class Tag*); struct Tag{}; int f(){return Tag(1);}")) {
                final Graph indexed=GraphPassGroup.run(GraphPassGroup.run(parser.parse(source),List.of(new ScopePass()),workers),
                    List.of(new DeclarationPass(false)),workers);
                reject(record(indexed,returned(indexed,"f"),indexed.scope(indexed.root()).orElseThrow(),
                    List.of(function(indexed,"Tag"))),"f",workers);
            }
        }
    }

    private static Parser typesParser(){return new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build());}
    private static Graph record(final Graph graph,final NamedCall call,final Scope scope,final List<Function> candidates) {
        final var builder=graph.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"FOUND")
            .addProperty(call,Properties.CALL_CANDIDATE_COUNT,candidates.size()).addEdge(call,scope,Relation.CALL_LOOKUP_SCOPE);
        for(final Function candidate:candidates)builder.addEdge(call,candidate,Relation.CALL_CANDIDATE);
        return builder.create();
    }
    private static void reject(final Graph graph,final String function,final java.util.concurrent.ExecutorService workers) throws Exception {
        for(final Graph variant:variants(graph)) {
            final var use=returned(variant,function);
            assertTrue(variant.callLookup(use).isEmpty());
            final var checked=GraphPassGroup.run(variant,List.of(new CallLookupPass(),new ExpressionTypePass(null,true,true)),workers);
            assertTrue(checked.callLookup(use).isEmpty());
            assertTrue(targets(checked,use,Relation.CALLS).isEmpty());
        }
    }
    private static Graph omit(final Graph graph,final List<Node> omitted) {
        final var b=Graph.builder().setRoot(graph.root());
        for(final Node node:graph.nodes()) {
            for(final var edge:graph.edges(node))
                if(edge.relation()!=Relation.DECLARES || !omitted.contains(edge.node()))b.addEdge(node,edge);
            for(final var e:graph.properties(node).entrySet())
                if(node.property(e.getKey()).isEmpty())add(b,node,e.getKey(),e.getValue());
        }
        return b.create();
    }
    private static <T> void add(final Graph.Builder b,final Node node,final Property<T> property,final Object value) {
        b.addProperty(node,property,property.valueType().cast(value));
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static CallLookupResult lookup(final Graph graph,final NamedCall call,final CallLookupResult.Status expected) {
        final var result=graph.callLookup(call).orElseThrow();assertEquals(expected,result.status());return result;
    }
    private static List<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(edge->edge.relation()==relation).map(edge->edge.node()).toList();
    }
    private static ComputedType type(final Graph graph,final Node node) {
        return assertInstanceOf(ComputedType.class,targets(graph,node,Relation.HAS_TYPE).getFirst());
    }
    private static List<Function> functions(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(fn->fn.name().equals(name)).sorted(java.util.Comparator.comparingInt(fn->fn.fragment().orElseThrow().begin().offset())).toList();
    }
    private static Function function(final Graph graph,final String name) {
        final var all=functions(graph,name);assertEquals(1,all.size(),name);return all.getFirst();
    }
    private static NamedCall returned(final Graph graph,final String name) {
        final var statement=assertInstanceOf(Return.class,function(graph,name).body().statements().getLast());
        return assertInstanceOf(NamedCall.class,statement.expression().orElseThrow());
    }
    private static Declarator object(final Graph graph,final String name) {
        final var all=graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(item->item.name().equals(name)).toList();assertEquals(1,all.size(),name);return all.getFirst();
    }
    private static Identifier base(final Graph graph,final Declarator node) {
        return assertInstanceOf(Declaration.class,graph.parent(node).orElseThrow()).typeIdentifier().orElseThrow();
    }
    private static String text(final String source,final Node node) {
        final var fragment=node.fragment().orElseThrow();return source.substring(fragment.begin().offset(),fragment.end().offset());
    }
}
