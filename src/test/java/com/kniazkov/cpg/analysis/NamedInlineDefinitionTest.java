/*
 * Copyright 2027 Ivan Kniazkov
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

class NamedInlineDefinitionTest {
    private static final String GOAT="struct F; F* pre; typedef struct F {} Alias; F* post; Alias value; struct Holder { typedef struct A {} Item; Item field; };\n";

    @Test
    void exactGoatPublicCanonicalForwardBodyAndNestedAlias() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final var forward=((TranslationUnit)graph.root()).classes().getFirst();
                final var alias=find(graph,"Alias");final var actual=group(graph,alias).namedClassSpecifier().orElseThrow();
                final var item=find(graph,"Item");final var nested=group(graph,item).namedClassSpecifier().orElseThrow();
                final var pre=find(graph,"pre");final var post=find(graph,"post");
                final var value=find(graph,"value");final var field=find(graph,"field");
                for(final CppClass clazz:List.of(actual,nested)) {
                    final var site=InlineClassWitness.committed(graph,clazz);assertNotNull(site);
                    assertEquals(Set.of(site.scope()),graph.incoming(clazz,Relation.DECLARES));
                    assertEquals(DeclarationKind.TYPE_DEFINITION,graph.declarationKind(clazz).orElseThrow());
                    assertTrue(clazz.property(Properties.TYPE_NAME).isEmpty());
                    assertTrue(targets(graph,clazz,Relation.LINKAGE_TYPEDEF).isEmpty());
                }
                assertEquals(34,InlineClassWitness.committed(graph,actual).nameEnd());
                assertEquals(99,InlineClassWitness.committed(graph,nested).nameEnd());
                assertEquals(Set.of(forward),targets(graph,base(graph,pre),Relation.REFERS_TO));
                assertEquals(Set.of(actual),targets(graph,base(graph,post),Relation.REFERS_TO));
                assertSame(type(graph,pre),type(graph,post));
                assertSame(type(graph,forward),type(graph,actual));
                assertSame(type(graph,actual),type(graph,alias));assertSame(type(graph,alias),type(graph,value));
                assertEquals(Set.of(alias),targets(graph,base(graph,value),Relation.REFERS_TO));
                assertEquals(Set.of(forward),targets(graph,type(graph,actual),Relation.TYPE_DECLARATION));
                assertEquals(Set.of(type(graph,actual)),targets(graph,type(graph,pre),Relation.TYPE_ELEMENT));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE,ClassNameIndex.completeness(graph,forward,pre));
                assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.completeness(graph,forward,post));
                assertNotSame(type(graph,nested),type(graph,actual));
                assertSame(type(graph,nested),type(graph,item));assertSame(type(graph,item),type(graph,field));
                assertEquals(Set.of(item),targets(graph,base(graph,field),Relation.REFERS_TO));
                assertEquals(Set.of(nested),targets(graph,type(graph,nested),Relation.TYPE_DECLARATION));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void earlierElaboratedAnchorAndActualBodyUseOneIdentity() throws Exception {
        final String source="struct F* pre; typedef struct F{} Alias; F* post; Alias value;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var first=base(graph,find(graph,"pre"));final var alias=find(graph,"Alias");
                final var actual=group(graph,alias).namedClassSpecifier().orElseThrow();
                assertEquals(List.of(first),graph.identifierDeclarationClaims());
                assertTrue(ClassNameIndex.verifiedIntroducedOccurrence(graph,first));
                assertSame(first,ClassNameIndex.anchor(graph,actual));assertSame(type(graph,first),type(graph,alias));
                assertSame(type(graph,alias),type(graph,find(graph,"value")));
                assertEquals(Set.of(first),targets(graph,type(graph,actual),Relation.TYPE_DECLARATION));
                assertEquals(Set.of(actual),targets(graph,base(graph,find(graph,"post")),Relation.REFERS_TO));
                assertTrue(targets(graph,first,Relation.REFERS_TO).isEmpty());
                assertSame(type(graph,find(graph,"pre")),type(graph,find(graph,"post")));
            }
        }
    }

    @Test
    void laterWrongKeyAndDuplicateDiagnoseActualNameWithoutAliasType() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("union F; F* pre; typedef struct F{} Alias; Alias value; int tail;",
                "struct F{}; F* pre; typedef struct F{} Alias; Alias value; int tail;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var alias=find(graph,"Alias");final var actual=group(graph,alias).namedClassSpecifier().orElseThrow();
                    assertNotNull(InlineClassWitness.committed(graph,actual));assertNull(ClassNameIndex.anchor(graph,actual));
                    assertTrue(targets(graph,actual,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph,alias,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph,find(graph,"value"),Relation.HAS_TYPE).isEmpty());
                    assertEquals(Set.of(alias),targets(graph,base(graph,find(graph,"value")),Relation.REFERS_TO));
                    assertEquals(ComputedType.Kind.POINTER,type(graph,find(graph,"pre")).kind());
                    assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                    final var errors=DiagnosticCollector.collect(graph);assertEquals(1,errors.size());
                    final var error=errors.getFirst();assertEquals(source.startsWith("union")?DiagnosticCodes.CONFLICTING_CLASS_KEY:
                        DiagnosticCodes.DUPLICATE_CLASS_DEFINITION,error.code());
                    final int offset=source.indexOf("F{} Alias");assertEquals(offset,error.fragment().orElseThrow().begin().offset());
                    assertEquals(offset+1,error.fragment().orElseThrow().end().offset());
                    assertEquals(Set.of(error),targets(graph,actual,Relation.HAS_DIAGNOSTIC));
                }
            }
        }
    }

    @Test
    void selectedProductsAndSyntaxDoNotPublishUnrequestedAuthority() throws Exception {
        for(final AnalysisResult mode:List.of(AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,
            AnalysisResult.CFG,AnalysisResult.DIAGNOSTICS)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                for(final Graph graph:variants(parser.parse(GOAT))) {
                    final var alias=find(graph,"Alias");final var actual=group(graph,alias).namedClassSpecifier().orElseThrow();
                    final boolean declared=mode==AnalysisResult.DECLARATIONS || mode==AnalysisResult.REFERS_TO || mode==AnalysisResult.HAS_TYPE;
                    assertEquals(declared,InlineClassWitness.committed(graph,actual)!=null);
                    if(mode==AnalysisResult.HAS_TYPE) assertSame(type(graph,actual),type(graph,alias));
                    else assertTrue(targets(graph,alias,Relation.HAS_TYPE).isEmpty());
                    final var forward=((TranslationUnit)graph.root()).classes().getFirst();
                    final var pre=base(graph,find(graph,"pre"));
                    final var post=base(graph,find(graph,"post"));
                    final var writtenAlias=base(graph,find(graph,"value"));
                    // Public HAS_TYPE has always depended on the reference product.
                    if(mode==AnalysisResult.REFERS_TO || mode==AnalysisResult.HAS_TYPE) {
                        assertEquals(Set.of(alias),targets(graph,writtenAlias,Relation.REFERS_TO));
                        assertEquals(Set.of(forward),targets(graph,pre,Relation.REFERS_TO));
                        assertEquals(Set.of(actual),targets(graph,post,Relation.REFERS_TO));
                    } else {
                        assertTrue(targets(graph,writtenAlias,Relation.REFERS_TO).isEmpty());
                        assertTrue(targets(graph,pre,Relation.REFERS_TO).isEmpty());
                        assertTrue(targets(graph,post,Relation.REFERS_TO).isEmpty());
                    }
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());
                }
            }
        }
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph=parser.parse(GOAT);assertTrue(graph.edges(find(graph,"Alias")).isEmpty());
            assertTrue(graph.incoming(group(graph,find(graph,"Alias")).namedClassSpecifier().orElseThrow(),Relation.DECLARES).isEmpty());
        }
    }

    @Test
    void malformedContainingAliasClaimDoesNotAcquireTypeOrUnshadowItsName() throws Exception {
        final String source="typedef int Alias; void f(){typedef struct A{} Alias; Alias local; int tail;}";
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build());
            var workers=Executors.newSingleThreadExecutor()) {
            final var original=parser.parse(source);
            final var alias=original.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                .filter(d->d.name().equals("Alias") && group(original,d).namedClassSpecifier().isPresent()).findFirst().orElseThrow();
            assertNotNull(InlineClassWitness.committed(original,group(original,alias).namedClassSpecifier().orElseThrow()));
            for(final boolean removeOwner:List.of(false,true)) {
                final var b=Graph.builder().setRoot(original.root());
                for(final Node node:original.nodes()) {
                    for(final Edge edge:original.edges(node)) if(!removeOwner || edge.node()!=alias || edge.relation()!=Relation.DECLARES) b.addEdge(node,edge);
                    for(final var property:original.properties(node).entrySet()) if(node.property(property.getKey()).isEmpty()
                        && (removeOwner || node!=alias || !property.getKey().equals(Properties.DECLARATION_OFFSET))) add(b,node,property.getKey(),property.getValue());
                }
                if(!removeOwner) b.addProperty(alias,Properties.DECLARATION_OFFSET,alias.fragment().orElseThrow().begin().offset()+1);
                for(final Graph imported:variants(b.create())) {
                    final var localAlias=imported.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                        .filter(d->d.name().equals("Alias") && group(imported,d).namedClassSpecifier().isPresent()).findFirst().orElseThrow();
                    final var typed=GraphPassGroup.run(imported,List.of(new DeclarationTypePass(),new NameLookupPass()),workers);
                    assertTrue(targets(typed,localAlias,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(typed,find(typed,"local"),Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(typed,base(typed,find(typed,"local")),Relation.REFERS_TO).isEmpty());
                    assertEquals(ComputedType.Kind.INT,type(typed,find(typed,"tail")).kind());
                }
            }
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
    private static Declaration group(final Graph graph,final Declarator d) {
        return assertInstanceOf(Declaration.class,graph.parent(d).orElseThrow());
    }
    private static Identifier base(final Graph graph,final Declarator d) {return group(graph,d).typeIdentifier().orElseThrow();}
    private static Set<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(edge->edge.relation()==relation).map(Edge::node).collect(java.util.stream.Collectors.toSet());
    }
    private static ComputedType type(final Graph graph,final Node node) {
        final var types=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,types.size(),node.toString());
        return assertInstanceOf(ComputedType.class,types.iterator().next());
    }
}
