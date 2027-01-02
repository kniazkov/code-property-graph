/*
 * Copyright 2027 Ivan Kniazkov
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
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ImportedInlineClassOccurrenceTest {
    private static final String GOAT="struct F; F* pre; typedef struct F {} Alias; F* post; struct Holder { typedef struct A {} Item; };\n";

    @Test
    void originalPublicParserProducesOnlyActualInlineClassAndAliasAuthority() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                for(final CppClass actual:inline(graph)) {
                    final var site=InlineClassWitness.committed(graph,actual);assertNotNull(site);
                    assertNotNull(ClassNameIndex.anchor(graph,actual));assertEquals(Set.of(site.scope()),graph.incoming(actual,Relation.DECLARES));
                    assertEquals(DeclarationKind.TYPE_DEFINITION,graph.declarationKind(actual).orElseThrow());
                    assertEquals(ComputedType.Kind.CLASS,type(graph,actual).kind());
                }
                assertSame(type(graph,find(graph,"pre")),type(graph,find(graph,"post")));
                assertSame(type(graph,inline(graph).getFirst()),type(graph,find(graph,"Alias")));
                assertSame(type(graph,inline(graph).getLast()),type(graph,find(graph,"Item")));
            }
        }
    }

    @Test
    void actualImportedForwardAndBodyUseOneAnchorWithLexicalBeforeAndAfter() throws Exception {
        try(var workers=Executors.newSingleThreadExecutor()) {
            final Graph indexed=index(GOAT,workers);final var actual=inline(indexed).getFirst();
            assertNotNull(InlineClassWitness.actual(indexed,actual));assertNull(InlineClassWitness.committed(indexed,actual));
            final Graph prepared=claimAll(indexed,GOAT);
            for(final Graph imported:variants(prepared)) {
                final var f=((TranslationUnit)imported.root()).classes().getFirst();final var body=inline(imported).getFirst();
                final var site=InlineClassWitness.committed(imported,body);assertNotNull(site);
                assertEquals("struct F {}",text(GOAT,body));assertEquals(GOAT.indexOf("F {}")+1,site.nameEnd());
                assertSame(f,ClassNameIndex.anchor(imported,body));assertSame(f,ClassNameIndex.anchor(imported,f));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE,ClassNameIndex.completeness(imported,f,find(imported,"pre")));
                assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.completeness(imported,f,find(imported,"post")));
                final Graph typed=analyze(imported,workers);final var forward=((TranslationUnit)typed.root()).classes().getFirst();final var actualBody=inline(typed).getFirst();
                final var pre=find(typed,"pre");final var post=find(typed,"post");
                assertEquals(Set.of(forward),targets(typed,base(typed,pre),Relation.REFERS_TO));
                assertEquals(Set.of(actualBody),targets(typed,base(typed,post),Relation.REFERS_TO));
                assertSame(type(typed,forward),type(typed,actualBody));assertSame(type(typed,pre),type(typed,post));
                assertEquals(Set.of(forward),targets(typed,type(typed,forward),Relation.TYPE_DECLARATION));
                assertTrue(ClassNameIndex.visibleDefinition(typed,type(typed,forward),pre).isEmpty());
                assertSame(actualBody,ClassNameIndex.visibleDefinition(typed,type(typed,forward),post).orElseThrow());
                assertSame(type(typed,actualBody),type(typed,find(typed,"Alias")));
                assertSame(type(typed,inline(typed).getLast()),type(typed,find(typed,"Item")));assertEquals(ComputedType.Kind.CLASS,type(typed,inline(typed).getLast()).kind());
                assertTrue(typed.identifierDeclarationClaims().isEmpty());
            }
        }
    }

    @Test
    void actualClosingBodyAndInjectedNameAreSeparateFromCompleteness() throws Exception {
        final String source="struct F; F* before; typedef struct F { F* self; int field; } Alias; F* after;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(final Graph graph:variants(claimAll(index(source,workers),source))) {
                final var forward=((TranslationUnit)graph.root()).classes().getFirst();final var clazz=inline(graph).getFirst();
                final var self=find(graph,"self");assertNotNull(InlineClassWitness.committed(graph,clazz));
                assertSame(clazz,ClassNameIndex.injectedClassName(graph,graph.scope(clazz).orElseThrow(),base(graph,self)).orElseThrow());
                assertFalse(InlineClassWitness.completedAt(graph,clazz,self));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE,ClassNameIndex.completeness(graph,forward,self));
                assertTrue(InlineClassWitness.completedAt(graph,clazz,find(graph,"Alias")));
                assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.completeness(graph,forward,find(graph,"after")));
                final var typed=analyze(graph,workers);assertEquals(ComputedType.Kind.POINTER,type(typed,find(typed,"self")).kind());
                assertEquals(Set.of(inline(typed).getFirst()),targets(typed,base(typed,find(typed,"self")),Relation.REFERS_TO));
            }
        }
    }

    @Test
    void realMemberAndLocalSameSpellingClassIdentitiesRemainDistinct() throws Exception {
        final String source="struct H{typedef struct A{} Item; A field;}; struct J{typedef struct A{} Other; A field;}; void f(){typedef struct A{} Alias; A local;}";
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(final Graph graph:variants(claimAll(index(source,workers),source))) {
                final var typed=analyze(graph,workers);final var bodies=inline(typed);assertEquals(3,bodies.size());
                final var types=bodies.stream().map(b->type(typed,b)).toList();assertEquals(3,Set.copyOf(types).size());
                for(final CppClass body:bodies) {
                    final var claim=InlineClassWitness.committed(typed,body);assertNotNull(claim);assertSame(body,ClassNameIndex.anchor(typed,body));
                    assertSame(claim.scope(),ClassNameIndex.owner(typed,body));assertEquals(Set.of(body),targets(typed,type(typed,body),Relation.TYPE_DECLARATION));
                }
                final var fields=typed.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast).filter(d->d.name().equals("field")||d.name().equals("local")).toList();
                assertEquals(3,fields.size());for(final Declarator d:fields) {
                    final var ref=targets(typed,base(typed,d),Relation.REFERS_TO);assertEquals(1,ref.size());
                    assertSame(type(typed,ref.iterator().next()),type(typed,d));
                }
                final var aliases=List.of("Item","Other","Alias");
                for(int i=0;i<aliases.size();i++) assertSame(type(typed,bodies.get(i)),type(typed,find(typed,aliases.get(i))));
            }
        }
    }

    @Test
    void compatibleClassStructButUnionConflictAndDuplicateFailClosed() throws Exception {
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(final String source:List.of("class F; F* before; typedef struct F{} Alias; F* after;",
                "union F; F* before; typedef struct F{} Alias; F* after;",
                "struct F{}; F* before; typedef struct F{} Alias; F* after;")) {
                final var graph=analyze(claimAll(index(source,workers),source),workers);final var body=inline(graph).getFirst();
                assertNotNull(InlineClassWitness.committed(graph,body));assertEquals(ComputedType.Kind.POINTER,type(graph,find(graph,"before")).kind());
                if(source.startsWith("class")) {
                    assertSame(((TranslationUnit)graph.root()).classes().getFirst(),ClassNameIndex.anchor(graph,body));
                    assertEquals(ComputedType.Kind.POINTER,type(graph,find(graph,"after")).kind());
                } else {
                    assertNull(ClassNameIndex.anchor(graph,body));assertTrue(targets(graph,find(graph,"after"),Relation.HAS_TYPE).isEmpty());
                }
            }
        }
    }

    @Test
    void laterElaboratedObjectRecognizesActualClaimAndDoesNotIntroduceAnotherIdentity() throws Exception {
        final String source="struct F; typedef struct F{} Alias; struct F* p; union F* bad; int tail;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(final Graph imported:variants(claimAll(index(source,workers),source))) {
                final var produced=GraphPassGroup.run(imported,List.of(new IntroducedClassDeclarationPass(true,true)),workers);
                assertTrue(produced.identifierDeclarationClaims().isEmpty());final var typed=analyze(produced,workers);
                assertEquals(Set.of(inline(typed).getFirst()),targets(typed,base(typed,find(typed,"p")),Relation.REFERS_TO));
                assertEquals(ComputedType.Kind.POINTER,type(typed,find(typed,"p")).kind());assertTrue(targets(typed,find(typed,"bad"),Relation.HAS_TYPE).isEmpty());
                assertTrue(DiagnosticCollector.collect(typed).stream().anyMatch(d->d.code().equals(DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY)));
                assertEquals(ComputedType.Kind.INT,type(typed,find(typed,"tail")).kind());
            }
        }
    }

    @Test
    void independentlyProducedEarlierElaboratedAnchorCompletesAtActualImportedBody() throws Exception {
        final String source="struct F* pre; typedef struct F{} Alias; F* post;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            final var indexed=index(source,workers);
            final var earlier=GraphPassGroup.run(indexed,List.of(new IntroducedClassDeclarationPass(true,true)),workers);
            assertEquals(1,earlier.identifierDeclarationClaims().size());
            for(final Graph imported:variants(claimAll(earlier,source))) {
                final var anchor=imported.identifierDeclarationClaims().getFirst();final var body=inline(imported).getFirst();
                assertTrue(ClassNameIndex.verifiedIntroducedOccurrence(imported,anchor));assertSame(anchor,ClassNameIndex.anchor(imported,body));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE,ClassNameIndex.completeness(imported,anchor,find(imported,"pre")));
                assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.completeness(imported,anchor,find(imported,"post")));
                final var typed=analyze(imported,workers);final var clazz=inline(typed).getFirst();
                final var first=typed.identifierDeclarationClaims().getFirst();
                assertSame(type(typed,first),type(typed,clazz));assertEquals(Set.of(first),targets(typed,type(typed,clazz),Relation.TYPE_DECLARATION));
                assertEquals(Set.of(clazz),targets(typed,base(typed,find(typed,"post")),Relation.REFERS_TO));
            }
        }
    }

    @Test
    void actualInlineOwnByValueMemberRemainsIncompleteDuringBody() throws Exception {
        final String source="typedef struct F{F self; int x;} Alias; int tail;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(final Graph imported:variants(claimAll(index(source,workers),source))) {
                final var actual=inline(imported).getFirst();assertEquals(ClassNameIndex.Completeness.INCOMPLETE,
                    ClassNameIndex.completeness(imported,actual,find(imported,"self")));
                final var typed=analyze(imported,workers);
                final var diagnostics=DiagnosticCollector.collect(typed);assertEquals(1,diagnostics.size());
                assertEquals(DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION,diagnostics.getFirst().code());
                assertEquals("self",text(source,diagnostics.getFirst()));assertEquals(ComputedType.Kind.INT,type(typed,find(typed,"tail")).kind());
            }
        }
    }

    @Test
    void importedWrongOffsetForeignScopeAndOmittedClaimRemainPending() throws Exception {
        final String source="struct H{typedef struct A{} Item; A field;}; A* outside;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            final var indexed=index(source,workers);final var clazz=inline(indexed).getFirst();final var outer=graphScope(indexed,clazz);
            final int end=source.indexOf("A{}");
            for(final Graph prepared:List.of(indexed,claim(indexed,clazz,outer,end),claim(indexed,clazz,indexed.scope(indexed.root()).orElseThrow(),end+1))) {
                for(final Graph imported:variants(prepared)) {
                    final var actual=inline(imported).getFirst();assertNull(InlineClassWitness.committed(imported,actual));assertNull(ClassNameIndex.anchor(imported,actual));
                    final var typed=analyze(imported,workers);assertTrue(targets(typed,inline(typed).getFirst(),Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(typed,find(typed,"field"),Relation.HAS_TYPE).isEmpty());assertTrue(targets(typed,find(typed,"outside"),Relation.HAS_TYPE).isEmpty());
                }
            }
        }
    }

    @Test
    void derivedSameNameTypedefAndMacroHiddenAreNotEligibleEvenWithForgedClaim() throws Exception {
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(final String source:List.of("typedef struct F{} *F; F* p;","#define NAME F\nstruct NAME{} object; F* p;")) {
                final var indexed=index(source,workers);final var clazz=inline(indexed).getFirst();assertNull(InlineClassWitness.actual(indexed,clazz));
                final var prepared=claim(indexed,clazz,graphScope(indexed,clazz),clazz.fragment().orElseThrow().begin().offset()+8);
                assertNull(InlineClassWitness.committed(prepared,clazz));assertNull(ClassNameIndex.anchor(prepared,clazz));
                assertTrue(targets(analyze(prepared,workers),find(prepared,"p"),Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    @Test
    void exactSameNameImportedClaimUsesOnlyActualClassAndAlias() throws Exception {
        final String source="typedef struct F{} F; F value;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            final var indexed=index(source,workers);final var actual=inline(indexed).getFirst();
            assertNotNull(InlineClassWitness.actual(indexed,actual));
            assertNull(InlineClassWitness.committed(indexed,actual));
            final var prepared=claimAll(indexed,source);
            for(final Graph graph:variants(prepared)) {
                final var body=inline(graph).getFirst();
                assertNotNull(InlineClassWitness.committed(graph,body));
                assertSame(body,ClassNameIndex.anchor(graph,body));
                final var typed=analyze(graph,workers);
                final var alias=find(typed,"F");final var value=find(typed,"value");
                assertSame(type(typed,inline(typed).getFirst()),type(typed,alias));
                assertSame(type(typed,alias),type(typed,value));
                assertEquals(Set.of(alias),targets(typed,base(typed,value),Relation.REFERS_TO));
            }
            final var forged=claim(indexed,actual,graphScope(indexed,actual),
                actual.fragment().orElseThrow().begin().offset()+7);
            assertNull(InlineClassWitness.committed(forged,actual));
            assertTrue(targets(analyze(forged,workers),find(forged,"value"),Relation.HAS_TYPE).isEmpty());
        }
    }

    @Test
    void actualMixedClassAndValueKeepOldIndependentBucketProof() throws Exception {
        final String source="struct A{} object; int A; void f(){A;} struct A* p;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(final Graph imported:variants(claimAll(index(source,workers),source))) {
                final var typed=analyze(imported,workers);final var value=find(typed,"A");
                final var use=typed.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast).filter(v->v.name().equals("A")).findFirst().orElseThrow();
                assertEquals(Set.of(value),targets(typed,use,Relation.REFERS_TO));assertEquals(ComputedType.Kind.INT,type(typed,value).kind());
                final var expressions=GraphPassGroup.run(typed,List.of(new ExpressionTypePass()),workers);
                assertEquals(ComputedType.Kind.INT,type(expressions,use).kind());
                assertEquals(Set.of(inline(typed).getFirst()),targets(typed,base(typed,find(typed,"p")),Relation.REFERS_TO));
            }
        }
    }

    @Test
    void contradictoryImportedWrittenKeyOrderAndOmittedBodyScopeAreRejected() throws Exception {
        final String source="struct F; typedef struct F{int x;} Alias; F* p;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            final var prepared=claimAll(index(source,workers),source);final var clazz=inline(prepared).getFirst();
            final int ordinal=clazz.property(Properties.TOKEN_ORDINAL).orElseThrow();
            final String wire=GraphSerializer.serialize(prepared);
            for(final String changed:List.of(wire.replace("\"tokenOrdinal\": "+ordinal,"\"tokenOrdinal\": "+(ordinal+1))
                .replace("\"declarationOrder\": "+(ordinal+1),"\"declarationOrder\": "+(ordinal+2)),
                wire.replace("\"classKey\": \"struct\"","\"classKey\": \"union\""))) {
                assertNotEquals(wire,changed);final Graph imported=GraphDeserializer.deserializeOrThrow(changed);
                assertNull(InlineClassWitness.committed(imported,inline(imported).getFirst()));
                assertTrue(targets(analyze(imported,workers),find(imported,"p"),Relation.HAS_TYPE).isEmpty());
            }
            final var b=Graph.builder().setRoot(prepared.root());
            for(final Node node:prepared.nodes()) {
                for(final Edge e:prepared.edges(node)) if(node!=clazz || e.relation()!=Relation.HAS_SCOPE) b.addEdge(node,e);
                for(final var e:prepared.properties(node).entrySet()) if(node.property(e.getKey()).isEmpty()) add(b,node,e.getKey(),e.getValue());
            }
            final var malformed=b.create();assertNull(InlineClassWitness.committed(malformed,clazz));
            assertNull(ClassNameIndex.anchor(malformed,clazz));
        }
    }

    @Test
    void contradictoryStoredTypeSpellingMustNotAuthenticateImportedClass() throws Exception {
        final String source="typedef struct F{int x;} Alias; F* p;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            final var valid=claimAll(index(source,workers),source);
            final String wire=GraphSerializer.serialize(valid);
            final String changed=wire.replace("\"typeSpelling\": \"struct F{int x;}\"","\"typeSpelling\": \"union F{int x;}\"");
            assertNotEquals(wire,changed);final Graph imported=GraphDeserializer.deserializeOrThrow(changed);
            assertNull(InlineClassWitness.committed(imported,inline(imported).getFirst()));
            assertNull(ClassNameIndex.anchor(imported,inline(imported).getFirst()));
            assertTrue(targets(analyze(imported,workers),find(imported,"p"),Relation.HAS_TYPE).isEmpty());
        }
    }

    @Test
    void rawStorageAndTypedefTokensAreExcludedButCvAndBodyRemainExact() throws Exception {
        final String source="typedef const struct A{int x;} Alias; extern const union U{int y;} object;";
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(final Graph graph:variants(claimAll(index(source,workers),source))) {
                assertEquals(2,inline(graph).size());
                for(final CppClass actual:inline(graph)) assertNotNull(InlineClassWitness.committed(graph,actual));
                final var typed=analyze(graph,workers);
                final var aliases=List.of("Alias","object");
                for(int i=0;i<aliases.size();i++) {
                    final var qualified=type(typed,find(typed,aliases.get(i)));
                    final var actual=inline(typed).get(i);
                    assertEquals(CvQualifiers.CONST,qualified.qualifiers());
                    assertEquals(Set.of(type(typed,actual)),targets(typed,qualified,Relation.TYPE_UNQUALIFIED));
                    assertEquals(Set.of(actual),targets(typed,qualified,Relation.TYPE_DECLARATION));
                }
            }
        }
    }

    @Test
    void separateSelectedProductsPublishAliasTypeWithoutOtherPrerequisites() throws Exception {
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(final Graph imported:variants(claimAll(index(GOAT,workers),GOAT))) {
                final var refs=GraphPassGroup.run(imported,List.of(new NameLookupPass()),workers);
                assertEquals(Set.of(inline(refs).getFirst()),targets(refs,base(refs,find(refs,"post")),Relation.REFERS_TO));
                assertTrue(refs.nodes().stream().noneMatch(n->!targets(refs,n,Relation.HAS_TYPE).isEmpty()));
                final var types=GraphPassGroup.run(imported,List.of(new DeclarationTypePass()),workers);
                assertEquals(ComputedType.Kind.POINTER,type(types,find(types,"post")).kind());
                assertTrue(types.nodes().stream().noneMatch(n->!targets(types,n,Relation.REFERS_TO).isEmpty()));
                assertSame(type(types,inline(types).getFirst()),type(types,find(types,"Alias")));
                assertTrue(types.identifierDeclarationClaims().isEmpty());
            }
        }
    }

    @Test
    void verifiedInlineLocalClassStillRejectsForgedOuterCallCandidateOnReadback() throws Exception {
        final String source="int A(); void f(){A(); struct A{} object; A();}";
        try(var workers=Executors.newSingleThreadExecutor()) {
            final var indexed=claimAll(index(source,workers),source);
            final var graph=GraphPassGroup.run(indexed,List.of(new CallLookupPass()),workers);
            final var calls=graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                .filter(call->call.name().equals("A")).sorted(Comparator.comparingInt(call->call.fragment().orElseThrow().begin().offset())).toList();
            assertEquals(2,calls.size());final var earlier=calls.getFirst();final var late=calls.getLast();
            assertEquals(CallLookupResult.Status.FOUND,graph.callLookup(earlier).orElseThrow().status());
            assertNotEquals(CallLookupResult.Status.FOUND,graph.callLookup(late).orElseThrow().status());
            final var b=Graph.builder().setRoot(graph.root());
            for(final Node node:graph.nodes()) {
                for(final Edge edge:graph.edges(node)) if(node!=late || edge.relation()!=Relation.CALL_LOOKUP_SCOPE
                    && edge.relation()!=Relation.CALL_CANDIDATE) b.addEdge(node,edge);
                for(final var e:graph.properties(node).entrySet()) if(node.property(e.getKey()).isEmpty()
                    && (node!=late || !e.getKey().equals(Properties.CALL_LOOKUP_STATUS) && !e.getKey().equals(Properties.CALL_CANDIDATE_COUNT))) add(b,node,e.getKey(),e.getValue());
            }
            final var forged=b.addProperty(late,Properties.CALL_LOOKUP_STATUS,"FOUND").addProperty(late,Properties.CALL_CANDIDATE_COUNT,1)
                .addEdge(late,graph.scope(graph.root()).orElseThrow(),Relation.CALL_LOOKUP_SCOPE)
                .addEdge(late,((TranslationUnit)graph.root()).functions().getFirst(),Relation.CALL_CANDIDATE).create();
            for(final Graph variant:variants(forged)) {
                final var actual=variant.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(call->call.name().equals("A")).max(Comparator.comparingInt(call->call.fragment().orElseThrow().begin().offset())).orElseThrow();
                assertTrue(variant.callLookup(actual).isEmpty());
            }
        }
    }

    @Test
    void equalSpellingInTwoTranslationUnitsHasNoSharedInlineOwnerOrType() throws Exception {
        final String source="typedef struct A{} Alias; A actual;";
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());var workers=Executors.newSingleThreadExecutor()) {
            final var syntax=parser.parseProject(List.of(new StringSource("left.cpp",source),new StringSource("right.cpp",source)));
            final var scopes=GraphPassGroup.run(syntax,List.of(new ScopePass()),workers);
            final var indexed=GraphPassGroup.run(scopes,List.of(new DeclarationPass()),workers);
            for(final Graph imported:variants(claimAll(indexed,source))) {
                final var typed=analyze(imported,workers);final var bodies=inline(typed);assertEquals(2,bodies.size());
                assertNotSame(type(typed,bodies.getFirst()),type(typed,bodies.getLast()));
                assertNotSame(ClassNameIndex.owner(typed,bodies.getFirst()),ClassNameIndex.owner(typed,bodies.getLast()));
            }
        }
    }

    private static <T> void add(final Graph.Builder b,final Node node,final Property<T> key,final Object value) {
        b.addProperty(node,key,key.valueType().cast(value));
    }

    private static Graph index(final String source,final ExecutorService workers) throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var syntax=parser.parse(source);final var scopes=GraphPassGroup.run(syntax,List.of(new ScopePass()),workers);
            return GraphPassGroup.run(scopes,List.of(new DeclarationPass()),workers);
        }
    }
    private static Graph analyze(final Graph graph,final ExecutorService workers) throws Exception {return GraphPassGroup.run(graph,List.of(new NameLookupPass(),new DeclarationTypePass()),workers);}
    private static Scope graphScope(final Graph graph,final CppClass actual) {return graph.scope(graph.parent(actual).orElseThrow()).orElseThrow();}
    private static Graph claim(final Graph graph,final CppClass actual,final Scope owner,final int offset) {
        return graph.edit().addEdge(owner,actual,Relation.DECLARES).addProperty(actual,Properties.DECLARATION_KIND,DeclarationKind.TYPE_DEFINITION.name())
            .addProperty(actual,Properties.DECLARATION_OFFSET,offset).create();
    }
    private static Graph claimAll(final Graph indexed,final String source) {
        Graph graph=indexed;for(final CppClass clazz:inline(indexed)) {
            final var range=clazz.fragment().orElseThrow();final int offset=source.indexOf(clazz.name(),range.begin().offset()+clazz.key().spelling().length())+clazz.name().length();
            graph=claim(graph,clazz,graphScope(graph,clazz),offset);
        }return graph;
    }
    private static List<CppClass> inline(final Graph graph) {return graph.treeNodes().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
        .flatMap(g->g.namedClassSpecifier().stream()).sorted(Comparator.comparingInt(c->c.fragment().orElseThrow().begin().offset())).toList();}
    private static List<Graph> variants(final Graph graph) throws Exception{return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));}
    private static Declarator find(final Graph graph,final String name){return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast).filter(d->d.name().equals(name)).findFirst().orElseThrow();}
    private static Identifier base(final Graph graph,final Declarator d){return ((Declaration)graph.parent(d).orElseThrow()).typeIdentifier().orElseThrow();}
    private static Set<Node> targets(final Graph graph,final Node node,final Relation relation){return graph.edges(node).stream().filter(e->e.relation()==relation).map(Edge::node).collect(java.util.stream.Collectors.toSet());}
    private static ComputedType type(final Graph graph,final Node node){final var types=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,types.size(),node.toString());return assertInstanceOf(ComputedType.class,types.iterator().next());}
    private static String text(final String source,final Node node){final var f=node.fragment().orElseThrow();return source.substring(f.begin().offset(),f.end().offset());}
}
