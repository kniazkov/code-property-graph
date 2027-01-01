/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class MixedClassHidingTest {
    private static final String GOAT = "struct Tag {}; int Tag; struct Tag *p; int f() { return Tag; }\n";

    @Test
    void exactGoatSeparatesClassTypeAndOrdinaryValueIdentity() throws Exception {
        try (var parser=new Parser(Language.CPP03)) {
            for (final Graph graph:variants(parser.parse(GOAT))) {
                final var unit=(TranslationUnit)graph.root();
                final var clazz=unit.classes().getFirst();
                final var value=object(graph,"Tag");
                final var p=object(graph,"p");
                final var use=variable(graph,"Tag");
                assertEquals("Tag",text(GOAT,use));
                assertEquals(GOAT.lastIndexOf("Tag"),use.fragment().orElseThrow().begin().offset());
                assertEquals(List.of(clazz),targets(graph,base(graph,p),Relation.REFERS_TO));
                assertEquals(List.of(type(graph,clazz)),targets(graph,type(graph,p),Relation.TYPE_ELEMENT));
                assertEquals(List.of(clazz),targets(graph,type(graph,clazz),Relation.TYPE_DECLARATION));
                assertEquals(List.of(value),targets(graph,use,Relation.REFERS_TO));
                assertSame(type(graph,value),type(graph,use));
                assertEquals(ComputedType.Kind.INT,type(graph,use).kind());
                assertEquals(Set.of(graph.scope(unit).orElseThrow()),graph.incoming(value,Relation.DECLARES));
                assertEquals(graph.incoming(value,Relation.DECLARES),graph.incoming(clazz,Relation.DECLARES));
                assertNotSame(type(graph,value),type(graph,clazz));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void bothDeclarationOrdersAndLaterCompatibleBodyRespectActualPrefix() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final String forward="struct Tag; Tag* early; int Tag; struct Tag* middle; int f(){return Tag;} struct Tag{}; struct Tag* late;";
            for(final Graph graph:variants(parser.parse(forward))) {
                final var classes=((TranslationUnit)graph.root()).classes();
                assertSame(type(graph,classes.getFirst()),type(graph,classes.getLast()));
                assertEquals(List.of(classes.getFirst()),targets(graph,base(graph,object(graph,"early")),Relation.REFERS_TO));
                assertEquals(List.of(classes.getFirst()),targets(graph,base(graph,object(graph,"middle")),Relation.REFERS_TO));
                assertEquals(List.of(classes.getLast()),targets(graph,base(graph,object(graph,"late")),Relation.REFERS_TO));
                assertEquals(List.of(object(graph,"Tag")),targets(graph,variable(graph,"Tag"),Relation.REFERS_TO));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            for(final Graph graph:variants(parser.parse("int Tag; int before(){return Tag;} struct Tag{}; struct Tag* p; int after(){return Tag;}"))) {
                final var value=object(graph,"Tag");
                final var uses=variables(graph,"Tag");
                assertEquals(2,uses.size());
                assertTrue(uses.stream().allMatch(use->targets(graph,use,Relation.REFERS_TO).equals(List.of(value))));
                assertEquals(List.of(((TranslationUnit)graph.root()).classes().getFirst()),
                    targets(graph,base(graph,object(graph,"p")),Relation.REFERS_TO));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            final var before=parser.parse("struct Tag{}; int f(){return Tag;} int Tag; int g(){return Tag;}");
            final var uses=variables(before,"Tag");
            assertTrue(targets(before,uses.getFirst(),Relation.REFERS_TO).isEmpty());
            assertEquals(List.of(object(before,"Tag")),targets(before,uses.getLast(),Relation.REFERS_TO));
        }
    }

    @Test
    void localAndIntroducedClassAnchorsRemainSeparateFromValues() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse("int f(){struct Tag{}; int Tag=3; struct Tag* a; return Tag;} int g(){int Tag=4; struct Tag{}; struct Tag* b; return Tag;}"))) {
                final var classes=graph.treeNodes().stream().filter(CppClass.class::isInstance).toList();
                final var values=objects(graph,"Tag");
                final var uses=variables(graph,"Tag");
                assertEquals(2,classes.size());assertEquals(2,values.size());assertEquals(2,uses.size());
                assertNotSame(type(graph,classes.getFirst()),type(graph,classes.getLast()));
                for(int i=0;i<2;i++) {
                    assertEquals(List.of(values.get(i)),targets(graph,uses.get(i),Relation.REFERS_TO));
                    assertTrue(targets(graph,values.get(i),Relation.DFG_READ).contains(uses.get(i)));
                }
                assertNotSame(type(graph,object(graph,"a")),type(graph,object(graph,"b")));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            for(final String source:List.of("void f(){int V=2; int r=3; struct V*p; V*r;}",
                "int P; void f(class P*){int x=1; P*x;}")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final String name=source.startsWith("void")?"V":"P";
                    final var use=variable(graph,name);
                    final var value=object(graph,name);
                    assertEquals(List.of(value),targets(graph,use,Relation.REFERS_TO));
                    assertSame(type(graph,value),type(graph,use));
                    assertEquals(1,graph.identifierDeclarationClaims().size());
                    final var anchor=graph.identifierDeclarationClaims().getFirst();
                    assertNotSame(type(graph,anchor),type(graph,value));
                    assertTrue(targets(graph,anchor,Relation.REFERS_TO).isEmpty());
                }
            }
        }
    }

    @Test
    void nearestTypeAliasAndMultipleNonTypesNeverExposeOuterValue() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of(
                "int Tag; int f(){struct Tag{}; return Tag;}",
                "struct Tag{}; int Tag; int f(){typedef int Tag; return Tag;}",
                "struct Tag{}; int Tag; int Tag; int f(){return Tag;}",
                "struct Tag{}; int Tag; typedef int Tag; int f(){return Tag;}",
                "struct Tag; union Tag; int Tag; int f(){return Tag;}",
                "struct Tag{}; int Tag; int f(){Unknown*Tag; return Tag;}")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var actual=variables(graph,"Tag").getLast();
                    assertEquals(source.lastIndexOf("Tag"),actual.fragment().orElseThrow().begin().offset());
                    assertTrue(targets(graph,actual,Relation.REFERS_TO).isEmpty(),source);
                }
            }
            final var external=parser.parse("struct Tag{}; int f(){int Tag=2; struct Tag* p; return Tag;}");
            assertEquals(List.of(object(external,"Tag")),targets(external,variable(external,"Tag"),Relation.REFERS_TO));
            final var sibling=parser.parseProject(List.of(new StringSource("a.cpp",GOAT),
                new StringSource("b.cpp","struct Tag{}; int g(){return Tag;}")));
            final var uses=variables(sibling,"Tag");
            assertEquals(2,uses.size());
            for(final var use:uses) {
                if(use.fragment().orElseThrow().source().name().equals("a.cpp"))
                    assertEquals(List.of(object(sibling,"Tag")),targets(sibling,use,Relation.REFERS_TO));
                else assertTrue(targets(sibling,use,Relation.REFERS_TO).isEmpty());
            }
        }
    }

    @Test
    void actualObjectCallDoesNotTurnIntoFunctionCandidate() throws Exception {
        final String source="struct Tag{}; int Tag; int f(){return Tag();}";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var call=graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .findFirst().orElseThrow();
                assertEquals(List.of(object(graph,"Tag")),targets(graph,call,Relation.REFERS_TO));
                assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                assertTrue(targets(graph,call,Relation.CALL_CANDIDATE).isEmpty());
            }
            final var callable=parser.parse("struct Tag{}; int Tag(); int f(){return Tag();}");
            final var call=callable.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                .findFirst().orElseThrow();
            assertTrue(targets(callable,call,Relation.REFERS_TO).isEmpty());
            final var actual=((TranslationUnit)callable.root()).functions().getFirst();
            assertEquals("Tag",actual.name());
            assertEquals(List.of(actual),callable.callLookup(call).orElseThrow().candidates());
            assertEquals(List.of(actual),targets(callable,call,Relation.CALL_CANDIDATE));
            assertEquals(List.of(actual),targets(callable,call,Relation.CALLS));
            assertSame(type(callable,actual),type(callable,call));
            assertTrue(callable.nodes().stream().flatMap(node->callable.edges(node).stream())
                .noneMatch(edge->edge.relation().isDataFlow()));
        }
    }

    @Test
    void omittedCloserAndMalformedScopeOrRoleDoNotProveMixedBucket() throws Exception {
        final Graph indexed=indexed("struct Tag{}; int Tag; int f(){int Tag=4; return Tag;}");
        final var uses=variable(indexed,"Tag");
        final var values=objects(indexed,"Tag");
        final var local=values.getLast();
        assertEquals(local,new NameLookupPass.Lookup(indexed).unqualified(uses).orElseThrow());
        final Graph omitted=copy(indexed,local,null);
        assertTrue(new NameLookupPass.Lookup(omitted).unqualified(uses).isEmpty());
        final Graph actual=indexed(GOAT);
        final var use=variable(actual,"Tag");
        final var clazz=((TranslationUnit)actual.root()).classes().getFirst();
        final var val=object(actual,"Tag");
        final var owner=actual.scope(actual.root()).orElseThrow();
        for(final Graph graph:List.of(actual.edit().addEdge(new Scope(null),clazz,Relation.DECLARES).create(),
            actual.edit().addEdge(new Scope(null),val,Relation.DECLARES).create(),
            actual.edit().addEdge(use,new Scope(null),Relation.HAS_SCOPE).create(),
            actual.edit().addEdge(owner,new Scope(null),Relation.PARENT_SCOPE).create(),
            copy(actual,null,val),copy(actual,clazz,null))) {
            assertTrue(new NameLookupPass.Lookup(graph).unqualified(use).isEmpty());
        }
        final Graph omittedEarlier=indexed("int Tag; struct Tag* p; struct Tag{}; int f(){return Tag;}");
        assertTrue(new NameLookupPass.Lookup(omittedEarlier).unqualified(variable(omittedEarlier,"Tag")).isEmpty());
        final Graph omittedHeader=indexed("int Tag; void h(class Tag*); struct Tag{}; int f(){return Tag;}");
        assertTrue(new NameLookupPass.Lookup(omittedHeader).unqualified(variable(omittedHeader,"Tag")).isEmpty());
        final Graph innerMixed=indexed("int Tag; int f(){struct Tag{}; int Tag; return Tag;}");
        final Node innerClass=innerMixed.treeNodes().stream().filter(CppClass.class::isInstance).findFirst().orElseThrow();
        final Graph missingBoth=copy(copy(innerMixed,innerClass,null),objects(innerMixed,"Tag").getLast(),null);
        assertTrue(new NameLookupPass.Lookup(missingBoth).unqualified(variable(innerMixed,"Tag")).isEmpty());
    }

    @Test
    void legacyAndDuplicateOrdinalMixedPrefixAreNotProof() throws Exception {
        try (var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var workers=Executors.newSingleThreadExecutor()) {
            final var raw=parser.parse(GOAT);
            final var clazz=((TranslationUnit)raw.root()).classes().getFirst();
            final var val=object(raw,"Tag");
            final int duplicate=val.property(Properties.TOKEN_ORDINAL).orElseThrow();
            for(final NameOrder order:List.of(NameOrder.ABSENT,new NameOrder(duplicate,duplicate+1))) {
                final var replacement=new CppClass(clazz.fragment().orElseThrow(),clazz.name(),clazz.members(),order,
                    clazz.key(),clazz.isDefinition());
                final Graph changed=GraphTreeReplacer.replace(raw,Map.of(clazz,replacement)).orElseThrow();
                final Graph indexed=GraphPassGroup.run(GraphPassGroup.run(changed,List.of(new ScopePass()),workers),
                    List.of(new DeclarationPass(false)),workers);
                assertTrue(new NameLookupPass.Lookup(indexed).unqualified(variable(indexed,"Tag")).isEmpty());
            }
            final var project=parser.parseProject(List.of(new StringSource("a.cpp",GOAT),
                new StringSource("b.cpp","struct Tag{};")));
            final var indexed=GraphPassGroup.run(GraphPassGroup.run(project,List.of(new ScopePass()),workers),
                List.of(new DeclarationPass(false)),workers);
            final var units=((Project)indexed.root()).translationUnits();
            final var foreign=indexed.edit().addEdge(indexed.scope(units.getFirst()).orElseThrow(),
                units.getLast().classes().getFirst(),Relation.DECLARES).create();
            assertTrue(new NameLookupPass.Lookup(foreign).unqualified(variable(foreign,"Tag")).isEmpty());
        }
    }

    @Test
    void ownArraySuffixKeepsExistingPointOfDeclarationGuard() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse("int Tag=3; void f(){int Tag[Tag];}"))) {
                final var use=variable(graph,"Tag");
                assertEquals(List.of(objects(graph,"Tag").getFirst()),targets(graph,use,Relation.REFERS_TO));
            }
            final var mixed=parser.parse("struct Tag{}; int Tag[Tag];");
            assertTrue(targets(mixed,variable(mixed,"Tag"),Relation.REFERS_TO).isEmpty());
        }
    }

    @Test
    void selectedProductsNeverNeedPreliminaryTypeOrFlowFacts() throws Exception {
        for(final var product : List.of(AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.DFG,AnalysisResult.CFG)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(product).build())) {
                for(final Graph graph:variants(parser.parse(GOAT))) {
                    final var use=variable(graph,"Tag");
                    final var value=object(graph,"Tag");
                    assertEquals(product!=AnalysisResult.CFG,targets(graph,use,Relation.REFERS_TO).equals(List.of(value)));
                    assertEquals(product==AnalysisResult.HAS_TYPE || product==AnalysisResult.DFG,
                        !targets(graph,use,Relation.HAS_TYPE).isEmpty());
                    if(product==AnalysisResult.REFERS_TO || product==AnalysisResult.CFG)
                        assertTrue(targets(graph,value,Relation.DFG_READ).isEmpty());
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());
                }
            }
        }
    }

    private static Graph indexed(final String source) throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            final var syntax=parser.parse(source);
            return GraphPassGroup.run(GraphPassGroup.run(syntax,List.of(new ScopePass()),workers),
                List.of(new DeclarationPass(false)),workers);
        }
    }
    private static Graph copy(final Graph graph,final Node omit,final Node omitKind) {
        final var b=Graph.builder().setRoot(graph.root());
        for(final Node node:graph.nodes()) {
            for(final var edge:graph.edges(node)) {
                if(edge.relation()!=Relation.DECLARES || edge.node()!=omit) b.addEdge(node,edge);
            }
            for(final var e:graph.properties(node).entrySet()) {
                if(node.property(e.getKey()).isPresent() || node==omitKind && e.getKey()==Properties.DECLARATION_KIND) continue;
                add(b,node,e.getKey(),e.getValue());
            }
        }
        return b.create();
    }
    private static <T> void add(final Graph.Builder b,final Node node,final Property<T> property,final Object value) {
        b.addProperty(node,property,property.valueType().cast(value));
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static List<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(edge->edge.relation()==relation).map(edge->edge.node()).toList();
    }
    private static ComputedType type(final Graph graph,final Node node) {
        final var values=targets(graph,node,Relation.HAS_TYPE);
        assertEquals(1,values.size(),node.toString());
        return assertInstanceOf(ComputedType.class,values.getFirst());
    }
    private static List<Declarator> objects(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(item->item.name().equals(name)).sorted(java.util.Comparator.comparingInt(item->item.fragment().orElseThrow().begin().offset())).toList();
    }
    private static Declarator object(final Graph graph,final String name) {
        final var values=objects(graph,name);assertEquals(1,values.size(),name);return values.getFirst();
    }
    private static List<Variable> variables(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
            .filter(item->item.name().equals(name)).sorted(java.util.Comparator.comparingInt(item->item.fragment().orElseThrow().begin().offset())).toList();
    }
    private static Variable variable(final Graph graph,final String name) {
        final var values=variables(graph,name);assertEquals(1,values.size(),name);return values.getFirst();
    }
    private static Identifier base(final Graph graph,final Declarator node) {
        return assertInstanceOf(Declaration.class,graph.parent(node).orElseThrow()).typeIdentifier().orElseThrow();
    }
    private static String text(final String source,final Node node) {
        final var fragment=node.fragment().orElseThrow();
        return source.substring(fragment.begin().offset(),fragment.end().offset());
    }
}
