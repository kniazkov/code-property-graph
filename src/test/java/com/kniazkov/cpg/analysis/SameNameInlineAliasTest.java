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

class SameNameInlineAliasTest {
    private static final String GOAT="struct S { typedef struct A {} A; A field; }; typedef struct F {} F; F value; int tail;\n";

    @Test
    void exactGoatActualClassAndAliasShareCanonicalTypeWithoutMergingNames() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                check(graph,"A","field");
                check(graph,"F","value");
                assertNotSame(type(graph,find(graph,"field")),type(graph,find(graph,"value")));
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void beforeNameAndClosingBraceKeepTheirOwnTemporalMeaning() throws Exception {
        final String source="struct F; F* pre; typedef struct F { F* self; } F; F value; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var forward=((TranslationUnit)graph.root()).classes().getFirst();
                final var alias=find(graph,"F");final var actual=group(graph,alias).namedClassSpecifier().orElseThrow();
                final var pre=find(graph,"pre");final var self=find(graph,"self");final var value=find(graph,"value");
                assertEquals(Set.of(forward),targets(graph,base(graph,pre),Relation.REFERS_TO));
                assertEquals(Set.of(actual),targets(graph,base(graph,self),Relation.REFERS_TO));
                assertEquals(Set.of(alias),targets(graph,base(graph,value),Relation.REFERS_TO));
                assertSame(type(graph,forward),type(graph,actual));assertSame(type(graph,actual),type(graph,alias));
                assertSame(type(graph,alias),type(graph,value));assertSame(type(graph,pre),type(graph,self));
                assertEquals(Set.of(forward),targets(graph,type(graph,actual),Relation.TYPE_DECLARATION));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE,ClassNameIndex.completeness(graph,forward,pre));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE,ClassNameIndex.completeness(graph,forward,self));
                assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.completeness(graph,forward,value));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void selectedProductsNeverLeakPrivateTypeOrReferenceFacts() throws Exception {
        for(final AnalysisResult mode:List.of(AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,AnalysisResult.REFERS_TO,
            AnalysisResult.HAS_TYPE,AnalysisResult.CFG,AnalysisResult.DIAGNOSTICS)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                for(final Graph graph:variants(parser.parse(GOAT))) {
                    for(final String name:List.of("A","F")) {
                        final var alias=find(graph,name);final var body=group(graph,alias).namedClassSpecifier().orElseThrow();
                        final var value=find(graph,name.equals("A")?"field":"value");final var written=base(graph,value);
                        final boolean declared=mode==AnalysisResult.DECLARATIONS || mode==AnalysisResult.REFERS_TO || mode==AnalysisResult.HAS_TYPE;
                        final boolean referenced=mode==AnalysisResult.REFERS_TO || mode==AnalysisResult.HAS_TYPE;
                        assertEquals(declared,InlineClassWitness.committed(graph,body)!=null);
                        assertEquals(referenced?Set.of(alias):Set.of(),targets(graph,written,Relation.REFERS_TO));
                        if (mode==AnalysisResult.HAS_TYPE) assertSame(type(graph,body),type(graph,value));
                        else assertTrue(targets(graph,body,Relation.HAS_TYPE).isEmpty());
                    }
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());
                }
            }
        }
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph=parser.parse(GOAT);
            assertTrue(graph.incoming(group(graph,find(graph,"F")).namedClassSpecifier().orElseThrow(),Relation.DECLARES).isEmpty());
            assertTrue(graph.edges(find(graph,"value")).isEmpty());
        }
    }

    @Test
    void importedMissingOrForeignAliasClaimAndWrongOffsetCannotProveIdentity() throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build());
            var workers=Executors.newSingleThreadExecutor()) {
            final Graph original=parser.parse(GOAT);
            final var alias=find(original,"F");final var body=group(original,alias).namedClassSpecifier().orElseThrow();
            assertNotNull(InlineClassWitness.committed(original,body));
            for(final String damage:List.of("missing","foreign","offset")) {
                final var b=Graph.builder().setRoot(original.root());
                for(final Node node:original.nodes()) {
                    for(final Edge edge:original.edges(node)) if(edge.node()!=alias || edge.relation()!=Relation.DECLARES
                        || damage.equals("offset")) b.addEdge(node,edge);
                    for(final var entry:original.properties(node).entrySet()) if(node.property(entry.getKey()).isEmpty()
                        && (node!=alias || !damage.equals("offset") || !entry.getKey().equals(Properties.DECLARATION_OFFSET)))
                        add(b,node,entry.getKey(),entry.getValue());
                }
                if (damage.equals("foreign")) b.addEdge(original.scope(((TranslationUnit)original.root()).classes().getFirst()).orElseThrow(),alias,Relation.DECLARES);
                if (damage.equals("offset")) b.addProperty(alias,Properties.DECLARATION_OFFSET,alias.fragment().orElseThrow().begin().offset());
                for(final Graph imported:variants(b.create())) {
                    final var actual=group(imported,find(imported,"F")).namedClassSpecifier().orElseThrow();
                    assertNull(InlineClassWitness.committed(imported,actual));assertNull(ClassNameIndex.anchor(imported,actual));
                    final var typed=GraphPassGroup.run(imported,List.of(new NameLookupPass(),new DeclarationTypePass()),workers);
                    final var value=find(typed,"value");
                    assertTrue(targets(typed,base(typed,value),Relation.REFERS_TO).isEmpty());
                    assertTrue(targets(typed,value,Relation.HAS_TYPE).isEmpty());
                    assertEquals(ComputedType.Kind.INT,type(typed,find(typed,"tail")).kind());
                }
            }
        }
    }

    @Test
    void unresolvedOrNonDirectAliasesAndNestedElaboratedUsesRemainConservative() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("typedef const struct F{} F; F value; int tail;",
                "typedef struct F{} *F; F value; int tail;",
                "typedef struct F{} F,Other; F value; int tail;",
                "#define FNAME F\ntypedef struct FNAME{} F; F value; int tail;",
                "typedef int F; typedef struct F{} F; F value; int tail;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var body=graph.treeNodes().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
                        .flatMap(d->d.namedClassSpecifier().stream()).findFirst().orElseThrow();
                    assertNull(InlineClassWitness.committed(graph,body));
                    assertTrue(targets(graph,find(graph,"value"),Relation.HAS_TYPE).isEmpty());
                    assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                }
            }
            final var graph=parser.parse("typedef struct F{} F; struct F* marked; int tail;");
            final var marked=find(graph,"marked");final var alias=find(graph,"F");
            final var actual=group(graph,alias).namedClassSpecifier().orElseThrow();
            assertEquals(Set.of(actual),targets(graph,base(graph,marked),Relation.REFERS_TO));
            assertEquals(Set.of(type(graph,actual)),targets(graph,type(graph,marked),Relation.TYPE_ELEMENT));
            assertSame(type(graph,actual),type(graph,alias));
            assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            // The nested elaborated spelling remains outside the accepted member grammar.
            final var nested=parser.parse("struct S{typedef struct F{} F; struct F* marked;}; int tail;");
            assertTrue(nested.treeNodes().stream().noneMatch(node->node instanceof Declarator d && d.name().equals("marked")));
            assertEquals(ComputedType.Kind.INT,type(nested,find(nested,"tail")).kind());
        }
    }

    private static void check(final Graph graph,final String name,final String valueName) {
        final var alias=find(graph,name);final var clazz=group(graph,alias).namedClassSpecifier().orElseThrow();
        final var value=find(graph,valueName);final var site=InlineClassWitness.committed(graph,clazz);
        assertNotNull(site);assertNotSame(clazz,alias);
        assertEquals(DeclarationKind.TYPE_DEFINITION,graph.declarationKind(clazz).orElseThrow());
        assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(alias).orElseThrow());
        assertEquals(Set.of(site.scope()),graph.incoming(clazz,Relation.DECLARES));
        assertEquals(Set.of(site.scope()),graph.incoming(alias,Relation.DECLARES));
        assertSame(type(graph,clazz),type(graph,alias));assertSame(type(graph,alias),type(graph,value));
        assertEquals(Set.of(clazz),targets(graph,type(graph,clazz),Relation.TYPE_DECLARATION));
        assertEquals(Set.of(alias),targets(graph,base(graph,value),Relation.REFERS_TO));
        assertTrue(targets(graph,clazz,Relation.LINKAGE_TYPEDEF).isEmpty());
        assertTrue(graph.identifierDeclarationClaims().isEmpty());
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
