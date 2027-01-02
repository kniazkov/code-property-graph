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
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.json.Json;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class MemberElaboratedTypedefTest {
    private static final String GOAT="struct S { typedef struct A {} A; typedef struct B B; }; int tail;\n";
    private static final String B_ONLY="struct S { typedef struct B B; }; B* p;\n";

    @Test
    void originalCombinedHasActualAAndBWithoutAnyBClassOrAliasType() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final var s=((TranslationUnit)graph.root()).classes().getFirst();assertEquals("S",s.name());
                assertEquals(2,s.members().size());
                final var a=assertInstanceOf(Declaration.class,s.members().getFirst());
                assertEquals("A",a.namedClassSpecifier().orElseThrow().name());assertTrue(a.memberElaboratedTypedefKey().isEmpty());
                final var group=assertInstanceOf(Declaration.class,s.members().get(1));
                final var base=group.typeIdentifier().orElseThrow();final var alias=group.declarators().getFirst();
                assertEquals("typedef struct B B;",text(GOAT,group));assertEquals("B",text(GOAT,base));assertEquals("B",text(GOAT,alias));
                assertEquals(GOAT.indexOf("B B"),base.fragment().orElseThrow().begin().offset());
                assertEquals(GOAT.indexOf("B B")+2,alias.fragment().orElseThrow().begin().offset());
                assertEquals(12,base.property(Properties.TOKEN_ORDINAL).orElseThrow());assertTrue(base.property(Properties.DECLARATION_ORDER).isEmpty());
                assertEquals(13,alias.property(Properties.TOKEN_ORDINAL).orElseThrow());assertEquals(14,alias.property(Properties.DECLARATION_ORDER).orElseThrow());
                assertEquals("struct",group.memberElaboratedTypedefKey().orElseThrow());assertEquals("struct B",group.typeSpelling());
                assertTrue(group.isTypedef());assertTrue(group.elaboratedClassKey().isEmpty());assertTrue(group.inlineClassSpecifier().isEmpty());
                assertSame(s,graph.parent(group).orElseThrow());assertSame(group,graph.parent(base).orElseThrow());assertSame(group,graph.parent(alias).orElseThrow());
                assertEquals(Set.of(graph.scope(s).orElseThrow()),graph.incoming(alias,Relation.DECLARES));
                assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(alias).orElseThrow());
                assertWithheld(graph,group);
                final var actual=a.namedClassSpecifier().orElseThrow();
                assertEquals(Set.of(actual),targets(graph,type(graph,actual),Relation.TYPE_DECLARATION));
                assertSame(type(graph,actual),type(graph,a.declarators().getFirst()));
                assertEquals(ComputedType.Kind.CLASS,type(graph,s).kind());assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void originalBOnlyBlocksLaterOrdinaryAndElaboratedIntroductionInActualOuterScope() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of(B_ONLY,"struct S{typedef struct B B;}; struct B* p; int tail;",
                "void f(){struct S{typedef struct B Alias;}; struct B* p; int tail;}")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var group=marked(graph).getFirst();assertWithheld(graph,group);
                    final var p=find(graph,"p");final var base=group(graph,p).typeIdentifier().orElseThrow();
                    assertTrue(targets(graph,base,Relation.REFERS_TO).isEmpty());assertTrue(targets(graph,p,Relation.HAS_TYPE).isEmpty());
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    final var clazz=assertInstanceOf(CppClass.class,graph.parent(group).orElseThrow());
                    assertEquals(ComputedType.Kind.CLASS,type(graph,clazz).kind());
                    assertTrue(graph.blocksDeferredInlineName(graph.scope(graph.parent(clazz).orElseThrow()).orElseThrow(),"B",base));
                    assertTrue(graph.treeNodes().stream().noneMatch(node->node instanceof CppClass actual && actual.name().equals("B")));
                }
            }
        }
    }

    @Test
    void exactEarlierClassAndUsesRemainWhileLaterPossibleIntroductionIsWithheld() throws Exception {
        final String source="struct B{}; B* before; struct S{typedef struct B Alias;}; B* after; struct B* marked; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var b=((TranslationUnit)graph.root()).classes().getFirst();final var before=find(graph,"before");
                assertEquals(Set.of(b),targets(graph,group(graph,before).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(ComputedType.Kind.CLASS,type(graph,b).kind());assertEquals(ComputedType.Kind.POINTER,type(graph,before).kind());
                assertWithheld(graph,marked(graph).getFirst());
                for(final String name:List.of("after","marked")) {
                    final var d=find(graph,name);assertTrue(targets(graph,group(graph,d).typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());assertTrue(targets(graph,d,Relation.HAS_TYPE).isEmpty());
                }
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                assertTrue(graph.identifierDeclarationClaims().isEmpty());assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void differentNameSiblingScopeCloserNameAndOwnContainingClassRemainIndependent() throws Exception {
        final String source="struct B{}; struct C{}; void f(){ {struct S{typedef struct B Alias;}; struct B* p; C* c;} {B* sibling;} } struct Own{typedef struct Own Alias;};";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                assertEquals(2,marked(graph).size());marked(graph).forEach(group->assertWithheld(graph,group));
                assertTrue(targets(graph,find(graph,"p"),Relation.HAS_TYPE).isEmpty());
                for(final String name:List.of("c","sibling")) assertEquals(ComputedType.Kind.POINTER,type(graph,find(graph,name)).kind());
                final var own=((TranslationUnit)graph.root()).classes().getLast();assertEquals("Own",own.name());assertEquals(ComputedType.Kind.CLASS,type(graph,own).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void actualLocalMarkerDefersLaterChoiceButCloserValueStillChoosesActualExpression() throws Exception {
        final String source="int B=1; void f(){struct S{typedef struct B Alias;}; int n=2; B*n; {int B=1; int v=2; B*v;}}";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var block=((TranslationUnit)graph.root()).functions().getFirst().bodyOptional().orElseThrow();
                assertInstanceOf(AmbiguousStatement.class,block.statements().get(2));
                final var nearer=assertInstanceOf(Block.class,block.statements().get(3));
                assertInstanceOf(ExpressionStatement.class,nearer.statements().getLast());
                assertWithheld(graph,marked(graph).getFirst());assertTrue(graph.identifierDeclarationClaims().isEmpty());
            }
        }
    }

    @Test
    void actualLocalNonlocalNameAndMacroHiddenMarkerCannotInventAnAnchor() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final String local="void f(){struct S{typedef struct B Alias;}; B* p; int tail;}";
            for(final Graph graph:variants(parser.parse(local))) {
                final var block=((TranslationUnit)graph.root()).functions().getFirst().bodyOptional().orElseThrow();
                assertInstanceOf(AmbiguousStatement.class,block.statements().get(1));
                assertWithheld(graph,marked(graph).getFirst());assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            }
            final String macro="#define TYPE B\nstruct S{typedef struct TYPE Alias;}; struct B* p;";
            for(final Graph graph:variants(parser.parse(macro))) {
                assertWithheld(graph,marked(graph).getFirst());assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertTrue(targets(graph,find(graph,"p"),Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,group(graph,find(graph,"p")).typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
            }
        }
    }

    @Test
    void markedAliasCategoryIsDeferredInClassMethodAndNoNonlocalAliasIsInvented() throws Exception {
        final String source="struct S{typedef struct B Alias; void f(){Alias* q;}}; Alias* p; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var s=((TranslationUnit)graph.root()).classes().getFirst();final var method=assertInstanceOf(Function.class,s.members().getLast());
                assertInstanceOf(AmbiguousStatement.class,method.bodyOptional().orElseThrow().statements().getFirst());
                assertWithheld(graph,marked(graph).getFirst());assertTrue(targets(graph,find(graph,"p"),Relation.HAS_TYPE).isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            }
        }
    }

    @Test
    void actualClassStructUnionAndCvFormsKeepOnlyWrittenMarker() throws Exception {
        final String source="struct S{typedef class A Alias; typedef const struct B Other; typedef union U volatile Item;}; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var groups=marked(graph).stream().sorted(Comparator.comparingInt(g->g.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(List.of("class","struct","union"),groups.stream().map(g->g.memberElaboratedTypedefKey().orElseThrow()).toList());
                assertTrue(groups.get(1).isConst());assertTrue(groups.get(2).isVolatile());groups.forEach(group->assertWithheld(graph,group));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void unsupportedContextsAndDeclaratorsDoNotAcquireMarker() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("typedef struct B B; int tail;","void f(){typedef struct B B; int tail;}",
                "struct S{typedef enum E Alias;}; int tail;","struct S{typedef struct B* Alias;}; int tail;",
                "struct S{typedef struct B (Alias);}; int tail;","struct S{typedef struct B Alias[1];}; int tail;",
                "struct S{typedef struct B Alias();}; int tail;","struct S{typedef struct B A,Alias;}; int tail;",
                "struct S{typedef struct N::B Alias;}; int tail;","struct S{static typedef struct B Alias;}; int tail;")) {
                final var graph=parser.parse(source);assertTrue(marked(graph).isEmpty(),source);
            }
        }
    }

    @Test
    void selectedAndReadbackKeepOnlyPermittedFacts() throws Exception {
        for(final var mode:List.of(AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,
            AnalysisResult.DIAGNOSTICS,AnalysisResult.CFG,AnalysisResult.CALL_LOOKUP)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                for(final Graph graph:variants(parser.parse(B_ONLY))) {
                    assertWithheld(graph,marked(graph).getFirst());final var p=find(graph,"p");assertTrue(targets(graph,p,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph,group(graph,p).typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());
                }
            }
        }
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph=parser.parse(B_ONLY);assertEquals(1,marked(graph).size());assertTrue(graph.nodes().stream().allMatch(n->graph.edges(n).isEmpty()));
        }
    }

    @Test
    void importedForgedClaimCannotTurnWrittenMarkerIntoClassAnchor() throws Exception {
        try(var parser=new Parser(Language.CPP03);var workers=Executors.newSingleThreadExecutor()) {
            final var graph=parser.parse(B_ONLY);final var base=marked(graph).getFirst().typeIdentifier().orElseThrow();
            final var forged=graph.edit().addEdge(graph.scope(graph.root()).orElseThrow(),base,Relation.DECLARES)
                .addProperty(base,Properties.DECLARATION_KIND,DeclarationKind.TYPE_DECLARATION.name()).create();
            for(final Graph variant:variants(forged)) {
                final var token=marked(variant).getFirst().typeIdentifier().orElseThrow();assertFalse(ClassNameIndex.verifiedIntroducedOccurrence(variant,token));
                final var retyped=GraphPassGroup.run(variant,List.of(new NameLookupPass(),new DeclarationTypePass()),workers);
                assertTrue(targets(retyped,token,Relation.HAS_TYPE).isEmpty());assertTrue(targets(retyped,token,Relation.REFERS_TO).isEmpty());
                assertTrue(targets(retyped,find(retyped,"p"),Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    @Test
    void actualEarlierCallStaysFoundAndImportedLaterOuterCandidateIsRejected() throws Exception {
        final String source="int B(); void f(){B(); struct S{typedef struct B Alias;}; B();}";
        try(var parser=new Parser(Language.CPP03)) {
            final var graph=parser.parse(source);final var calls=graph.treeNodes().stream().filter(NamedCall.class::isInstance)
                .map(NamedCall.class::cast).filter(call->call.name().equals("B"))
                .sorted(Comparator.comparingInt(call->call.fragment().orElseThrow().begin().offset())).toList();
            assertEquals(2,calls.size());final var before=calls.getFirst();final var after=calls.getLast();
            assertEquals(CallLookupResult.Status.FOUND,graph.callLookup(before).orElseThrow().status());
            assertEquals(CallLookupResult.Status.UNPROVEN,graph.callLookup(after).orElseThrow().status());
            assertTrue(targets(graph,after,Relation.CALLS).isEmpty());
            final var b=Graph.builder().setRoot(graph.root());
            for(final Node node:graph.nodes()) {
                for(final Edge edge:graph.edges(node)) if(node!=after || edge.relation()!=Relation.CALL_LOOKUP_SCOPE
                    && edge.relation()!=Relation.CALL_CANDIDATE) b.addEdge(node,edge);
                for(final var e:graph.properties(node).entrySet()) if(node.property(e.getKey()).isEmpty()
                    && (node!=after || !e.getKey().equals(Properties.CALL_LOOKUP_STATUS) && !e.getKey().equals(Properties.CALL_CANDIDATE_COUNT)))
                    add(b,node,e.getKey(),e.getValue());
            }
            final var forged=b.addProperty(after,Properties.CALL_LOOKUP_STATUS,CallLookupResult.Status.FOUND.name())
                .addProperty(after,Properties.CALL_CANDIDATE_COUNT,1)
                .addEdge(after,graph.scope(graph.root()).orElseThrow(),Relation.CALL_LOOKUP_SCOPE)
                .addEdge(after,((TranslationUnit)graph.root()).functions().getFirst(),Relation.CALL_CANDIDATE).create();
            for(final Graph variant:variants(forged)) {
                final var actual=variant.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(call->call.name().equals("B")).max(Comparator.comparingInt(call->call.fragment().orElseThrow().begin().offset())).orElseThrow();
                assertTrue(variant.callLookup(actual).isEmpty());
            }
        }
    }

    @Test
    void contradictoryImportedOrderOrWrittenKeyNeverPermitsEarlierFallback() throws Exception {
        final String source="struct B{}; B* before; struct S{typedef struct B Alias;}; B* after;";
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());var workers=Executors.newSingleThreadExecutor()) {
            final var graph=parser.parse(source);final var token=marked(graph).getFirst().typeIdentifier().orElseThrow();
            final int ordinal=token.property(Properties.TOKEN_ORDINAL).orElseThrow();
            final String wire=GraphSerializer.serialize(graph);
            for(final String modified:List.of(wire.replace("\"tokenOrdinal\": "+ordinal,"\"tokenOrdinal\": "+(ordinal-1)),
                wire.replace("\"memberElaboratedTypedefKey\": \"struct\"","\"memberElaboratedTypedefKey\": \"union\""))) {
                assertNotEquals(wire,modified);final var imported=GraphDeserializer.deserializeOrThrow(modified);
                final var indexed=GraphPassGroup.run(imported,List.of(new ScopePass(),new DeclarationPass()),workers);
                final var retyped=GraphPassGroup.run(indexed,List.of(new NameLookupPass(),new DeclarationTypePass()),workers);
                final var before=find(retyped,"before");final var after=find(retyped,"after");
                for(final var d:List.of(before,after)) {
                    assertTrue(targets(retyped,group(retyped,d).typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                    assertTrue(targets(retyped,d,Relation.HAS_TYPE).isEmpty());
                }
                assertWithheld(retyped,marked(retyped).getFirst());
            }
        }
    }

    private static <T> void add(final Graph.Builder b,final Node node,final Property<T> key,final Object value) {
        b.addProperty(node,key,key.valueType().cast(value));
    }

    @Test
    void malformedWireDoesNotAdmitBothKeysNoTypedefMissingBaseOrEnum() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final var group=marked(parser.parse(B_ONLY)).getFirst();
            final String wire=GraphSerializer.serialize(Graph.builder().setRoot(group).create());
            for(final String modified:List.of(wire.replace("\"memberElaboratedTypedefKey\": \"struct\"","\"memberElaboratedTypedefKey\": \"enum\""),
                wire.replace("\"memberElaboratedTypedefKey\": \"struct\"","\"memberElaboratedTypedefKey\": \"struct\", \"elaboratedClassKey\": \"struct\""),
                wire.replace("\"typedef\": true","\"typedef\": false"))) {
                assertNotEquals(wire,modified);assertThrows(Exception.class,()->GraphDeserializer.deserializeOrThrow(modified));
            }
            final var builder=Declaration.TYPE.builder();assertTrue(builder.setProperty(Properties.TYPE_NAME,"B"));
            assertTrue(builder.setProperty(Properties.TYPEDEF,true));assertTrue(builder.setProperty(Properties.MEMBER_ELABORATED_TYPEDEF_KEY,"struct"));
            assertTrue(builder.setChildren(Identifiers.DECLARATOR,List.copyOf(group.declarators())));assertFalse(builder.valid());
            assertFalse(builder.setProperty(Properties.MEMBER_ELABORATED_TYPEDEF_KEY,"enum"));
        }
    }

    private static List<Graph> variants(final Graph graph) throws Exception { return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph))); }
    private static List<Declaration> marked(final Graph graph) { return graph.treeNodes().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast).filter(g->g.memberElaboratedTypedefKey().isPresent()).toList(); }
    private static Declarator find(final Graph graph,final String name) {return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast).filter(d->d.name().equals(name)).findFirst().orElseThrow();}
    private static Declaration group(final Graph graph,final Declarator item) {return assertInstanceOf(Declaration.class,graph.parent(item).orElseThrow());}
    private static Set<Node> targets(final Graph graph,final Node node,final Relation relation) {return graph.edges(node).stream().filter(e->e.relation()==relation).map(Edge::node).collect(java.util.stream.Collectors.toSet());}
    private static ComputedType type(final Graph graph,final Node node) {final var types=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,types.size(),node.toString());return assertInstanceOf(ComputedType.class,types.iterator().next());}
    private static String text(final String source,final Node node) {final var f=node.fragment().orElseThrow();return source.substring(f.begin().offset(),f.end().offset());}
    private static void assertWithheld(final Graph graph,final Declaration group) {
        final var base=group.typeIdentifier().orElseThrow();final var alias=group.declarators().getFirst();
        assertTrue(graph.incoming(base,Relation.DECLARES).isEmpty());assertTrue(graph.incoming(base,Relation.TYPE_DECLARATION).isEmpty());
        assertTrue(targets(graph,base,Relation.REFERS_TO).isEmpty());assertTrue(targets(graph,base,Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(graph,alias,Relation.HAS_TYPE).isEmpty());assertTrue(targets(graph,base,Relation.HAS_DIAGNOSTIC).isEmpty());
    }
}
