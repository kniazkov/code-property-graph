/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class SameNameElaboratedLookupTest {
    private static final String GOAT="typedef struct F {} F; struct F *p; F value; struct S { typedef struct A {} A; struct A *q; }; int tail;\n";
    private static final String DIRECT="typedef struct F {} F; struct F *p; F value; int tail;";

    @Test
    void exactGoatDirectMarkedUseNamesTheClassButNestedFormRemainsRecovery() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final var alias=find(graph,"F");final var body=group(graph,alias).namedClassSpecifier().orElseThrow();
                final var p=find(graph,"p");final var value=find(graph,"value");
                final var name=base(graph,p);
                assertEquals(GOAT.indexOf("F *p"),name.fragment().orElseThrow().begin().offset());
                assertEquals(GOAT.indexOf("F *p")+1,name.fragment().orElseThrow().end().offset());
                assertSame(body,ClassNameIndex.anchor(graph,body));
                assertEquals(Set.of(body),targets(graph,name,Relation.REFERS_TO));
                assertEquals(Set.of(alias),targets(graph,base(graph,value),Relation.REFERS_TO));
                assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(alias).orElseThrow());
                assertSame(type(graph,body),type(graph,value));assertSame(type(graph,body),type(graph,alias));
                assertEquals(Set.of(type(graph,body)),targets(graph,type(graph,p),Relation.TYPE_ELEMENT));
                assertEquals(Set.of(body),targets(graph,type(graph,body),Relation.TYPE_DECLARATION));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertTrue(graph.treeNodes().stream().noneMatch(node->node instanceof Declarator d && d.name().equals("q")));
                assertTrue(graph.treeNodes().stream().anyMatch(SyntaxError.class::isInstance));
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            }
        }
    }

    @Test
    void earlierForwardAndCompatibleLaterClassOccurrencesKeepCanonicalAnchor() throws Exception {
        final String source="struct F; struct F* pre; typedef struct F{F* self;} F; class F* p; struct F; struct F* later; F value; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var unit=(TranslationUnit)graph.root();final var forward=unit.classes().getFirst();final var last=unit.classes().getLast();
                final var alias=find(graph,"F");final var body=group(graph,alias).namedClassSpecifier().orElseThrow();
                final var pre=find(graph,"pre");final var self=find(graph,"self");final var p=find(graph,"p");final var later=find(graph,"later");
                assertEquals(Set.of(forward),targets(graph,base(graph,pre),Relation.REFERS_TO));
                assertEquals(Set.of(body),targets(graph,base(graph,self),Relation.REFERS_TO));
                assertEquals(Set.of(body),targets(graph,base(graph,p),Relation.REFERS_TO));
                assertEquals(Set.of(last),targets(graph,base(graph,later),Relation.REFERS_TO));
                assertSame(type(graph,pre),type(graph,p));assertSame(type(graph,p),type(graph,later));
                assertSame(type(graph,forward),type(graph,body));assertSame(type(graph,body),type(graph,alias));
                assertSame(type(graph,alias),type(graph,find(graph,"value")));
                assertEquals(Set.of(forward),targets(graph,type(graph,body),Relation.TYPE_DECLARATION));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE,ClassNameIndex.completeness(graph,forward,pre));
                assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.completeness(graph,forward,p));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void priorActualIntroducedIdentifierRemainsTheOnlyIntroduction() throws Exception {
        final String source="struct F* pre; typedef struct F{} F; struct F* p; F value; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var pre=base(graph,find(graph,"pre"));final var alias=find(graph,"F");final var body=group(graph,alias).namedClassSpecifier().orElseThrow();
                assertEquals(List.of(pre),graph.identifierDeclarationClaims());
                assertTrue(ClassNameIndex.verifiedIntroducedOccurrence(graph,pre));assertSame(pre,ClassNameIndex.anchor(graph,body));
                assertEquals(Set.of(body),targets(graph,base(graph,find(graph,"p")),Relation.REFERS_TO));
                assertSame(type(graph,pre),type(graph,body));assertEquals(Set.of(pre),targets(graph,type(graph,body),Relation.TYPE_DECLARATION));
                assertSame(type(graph,body),type(graph,find(graph,"value")));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void actualWrittenQualifierStorageAndCompatibleKeysAreVerified() throws Exception {
        final String source="typedef struct F{} F; const class F* p; extern struct F* q; struct F const *r; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var body=group(graph,find(graph,"F")).namedClassSpecifier().orElseThrow();
                for(final String name:List.of("p","q","r")) {
                    final var value=find(graph,name);
                    assertEquals(Set.of(body),targets(graph,base(graph,value),Relation.REFERS_TO),name);
                    assertEquals(ComputedType.Kind.POINTER,type(graph,value).kind());
                }
                assertSame(type(graph,find(graph,"p")),type(graph,find(graph,"r")));
                assertEquals(Set.of(type(graph,body)),targets(graph,type(graph,find(graph,"q")),Relation.TYPE_ELEMENT));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void provedClassKeyMismatchIsInvalidAndOrdinaryAliasMismatchStaysInvalid() throws Exception {
        final String source="typedef union U{int n;} U; union U* p; struct U* wrong; enum U* enumWrong; typedef struct {} Box; struct Box* bad; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var body=group(graph,find(graph,"U")).namedClassSpecifier().orElseThrow();
                assertEquals(Set.of(body),targets(graph,base(graph,find(graph,"p")),Relation.REFERS_TO));
                final var wrong=base(graph,find(graph,"wrong"));final var enumWrong=base(graph,find(graph,"enumWrong"));final var bad=base(graph,find(graph,"bad"));
                for(final var token:List.of(wrong,enumWrong,bad))
                    assertEquals(ElaboratedLookup.State.INVALID,ElaboratedLookup.prove(graph,token,new UnresolvedNameShadows(graph)).state());
                for(final String name:List.of("wrong","enumWrong","bad")) {
                    final var d=find(graph,name);assertTrue(targets(graph,d,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph,base(graph,d),Relation.REFERS_TO).isEmpty());
                }
                final var diagnostics=DiagnosticCollector.collect(graph);
                assertEquals(3,diagnostics.size());
                for(final var token:List.of(wrong,enumWrong,bad)) {
                    final var code=token==bad?DiagnosticCodes.INVALID_ELABORATED_ALIAS:DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY;
                    final var range=token.fragment().orElseThrow();
                    final var error=diagnostics.stream().filter(d->d.code().equals(code)
                        && d.fragment().orElseThrow().begin().equals(range.begin())).findFirst().orElseThrow();
                    assertEquals(range.end(),error.fragment().orElseThrow().end());
                    assertEquals(Set.of(error),targets(graph,token,Relation.HAS_DIAGNOSTIC));
                }
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            }
        }
    }

    @Test
    void selectedProductsReplaySameWrittenClassWithoutUnrequestedFacts() throws Exception {
        for(final AnalysisResult mode:List.of(AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,AnalysisResult.REFERS_TO,
            AnalysisResult.HAS_TYPE,AnalysisResult.CFG,AnalysisResult.DIAGNOSTICS)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                for(final Graph graph:variants(parser.parse(DIRECT))) {
                    final var alias=find(graph,"F");final var body=group(graph,alias).namedClassSpecifier().orElseThrow();
                    final var p=find(graph,"p");
                    final boolean declared=mode==AnalysisResult.DECLARATIONS || mode==AnalysisResult.REFERS_TO || mode==AnalysisResult.HAS_TYPE;
                    final boolean referenced=mode==AnalysisResult.REFERS_TO || mode==AnalysisResult.HAS_TYPE;
                    assertEquals(declared,InlineClassWitness.committed(graph,body)!=null);
                    assertEquals(referenced?Set.of(body):Set.of(),targets(graph,base(graph,p),Relation.REFERS_TO));
                    assertEquals(referenced?Set.of(alias):Set.of(),targets(graph,base(graph,find(graph,"value")),Relation.REFERS_TO));
                    if (mode==AnalysisResult.HAS_TYPE) assertEquals(Set.of(type(graph,body)),targets(graph,type(graph,p),Relation.TYPE_ELEMENT));
                    else assertTrue(targets(graph,p,Relation.HAS_TYPE).isEmpty());
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());
                }
            }
        }
    }

    @Test
    void importedOmittedForeignAndContradictoryClaimsStayUnknown() throws Exception {
        final String source="struct Other{}; "+DIRECT;
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build());
            var workers=Executors.newSingleThreadExecutor()) {
            final Graph original=parser.parse(source);
            final var alias=find(original,"F");final var body=group(original,alias).namedClassSpecifier().orElseThrow();
            final var p=find(original,"p");final var name=base(original,p);
            assertEquals(body,ElaboratedLookup.prove(original,name,new UnresolvedNameShadows(original)).classTarget().orElseThrow());
            for(final String damage:List.of("alias","class","foreign","offset","key","order")) {
                final var b=Graph.builder().setRoot(original.root());
                for(final Node node:original.nodes()) {
                    for(final Edge edge:original.edges(node)) if(edge.relation()!=Relation.DECLARES
                        || !(edge.node()==alias && List.of("alias","foreign").contains(damage) || edge.node()==body && damage.equals("class"))) b.addEdge(node,edge);
                    for(final var entry:original.properties(node).entrySet()) if(node.property(entry.getKey()).isEmpty()
                        && (node!=alias || !damage.equals("offset") || !entry.getKey().equals(Properties.DECLARATION_OFFSET))) add(b,node,entry.getKey(),entry.getValue());
                }
                if(damage.equals("foreign")) b.addEdge(original.scope(((TranslationUnit)original.root()).classes().getFirst()).orElseThrow(),alias,Relation.DECLARES);
                if(damage.equals("offset")) b.addProperty(alias,Properties.DECLARATION_OFFSET,alias.fragment().orElseThrow().begin().offset());
                final List<Graph> inputs;
                if(damage.equals("key") || damage.equals("order")) {
                    // Node-owned syntax properties are not graph properties:
                    // corrupt the actual readback syntax instead of adding an illegal override.
                    final String wire=GraphSerializer.serialize(original);
                    final String changed=damage.equals("key")?wire.replace("\"elaboratedClassKey\": \"struct\"","\"elaboratedClassKey\": \"union\"")
                        :wire.replace("\"tokenOrdinal\": "+name.property(Properties.TOKEN_ORDINAL).orElseThrow(),
                            "\"tokenOrdinal\": "+alias.property(Properties.TOKEN_ORDINAL).orElseThrow());
                    assertNotEquals(wire,changed);
                    inputs=variants(GraphDeserializer.deserializeOrThrow(changed));
                } else inputs=variants(b.create());
                for(final Graph imported:inputs) {
                    final var marked=base(imported,find(imported,"p"));
                    assertEquals(ElaboratedLookup.State.UNKNOWN,ElaboratedLookup.prove(imported,marked,new UnresolvedNameShadows(imported)).state(),damage);
                    final var typed=GraphPassGroup.run(imported,List.of(new NameLookupPass(),new DeclarationTypePass()),workers);
                    assertTrue(targets(typed,find(typed,"p"),Relation.HAS_TYPE).isEmpty(),damage);
                    assertTrue(targets(typed,base(typed,find(typed,"p")),Relation.REFERS_TO).isEmpty(),damage);
                    assertTrue(typed.identifierDeclarationClaims().isEmpty());
                }
            }
        }
    }

    @Test
    void unsupportedAliasHistoriesMacroAndNonDirectUsesDoNotAcquireClassAuthority() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("typedef struct F{} *F; struct F* p; int tail;",
                "typedef const struct F{} F; struct F* p; int tail;",
                "typedef struct F{} F,Other; struct F* p; int tail;",
                "typedef int F; typedef struct F{} F; struct F* p; int tail;",
                "struct F{}; typedef int F; struct F* p; int tail;",
                "typedef struct F{} F; typedef int F; struct F* p; int tail;",
                "typedef struct F{} F;\n#define KEY struct\nKEY F* p; int tail;",
                "typedef struct F{} F; void f(){struct F* p;} int tail;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var p=find(graph,"p");final var token=base(graph,p);
                    assertTrue(targets(graph,p,Relation.HAS_TYPE).isEmpty(),source);
                    assertTrue(targets(graph,token,Relation.REFERS_TO).isEmpty(),source);
                    assertTrue(graph.identifierDeclarationClaims().isEmpty(),source);
                    assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                }
            }
            final var graph=parser.parse("typedef struct F{} F; void g(struct F* p); int tail;");
            final var function=((TranslationUnit)graph.root()).functions().getFirst();final var param=function.parameters().getFirst();
            assertTrue(targets(graph,param,Relation.HAS_TYPE).isEmpty());
            assertTrue(targets(graph,param.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
            assertTrue(graph.identifierDeclarationClaims().isEmpty());
        }
    }

    private static <T> void add(final Graph.Builder b,final Node node,final Property<T> key,final Object value) {
        b.addProperty(node,key,key.valueType().cast(value));
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static Declarator find(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d->d.name().equals(name)).findFirst().orElseThrow();
    }
    private static Declaration group(final Graph graph,final Declarator decl) {
        return assertInstanceOf(Declaration.class,graph.parent(decl).orElseThrow());
    }
    private static Identifier base(final Graph graph,final Declarator decl) {return group(graph,decl).typeIdentifier().orElseThrow();}
    private static Set<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(e->e.relation()==relation).map(Edge::node).collect(java.util.stream.Collectors.toSet());
    }
    private static ComputedType type(final Graph graph,final Node node) {
        final var types=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,types.size(),node.toString());
        return assertInstanceOf(ComputedType.class,types.iterator().next());
    }
}
