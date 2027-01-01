/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;

class AnonymousClassIdentityTest {
    private static final String GOAT="typedef struct { int value; } Box; struct Holder { typedef Box Item; Item field; };\n";

    @Test
    void exactGoatOneActualUnnamedIdentityAndWrittenAliasChain() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final var box=find(graph,"Box");
                final var actual=specifier(graph,box);
                final var item=find(graph,"Item");final var field=find(graph,"field");
                final var holder=((TranslationUnit)graph.root()).classes().getFirst();
                final var base=anchor(graph,actual);
                assertSame(base,type(graph,box));assertSame(base,type(graph,item));assertSame(base,type(graph,field));
                assertEquals(Set.of(box),targets(graph,group(graph,item).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(Set.of(item),targets(graph,group(graph,field).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(Set.of(graph.scope(holder).orElseThrow()),graph.incoming(item,Relation.DECLARES));
                assertEquals(Set.of(graph.scope(holder).orElseThrow()),graph.incoming(field,Relation.DECLARES));
                assertEquals("struct { int value; }",text(GOAT,actual));
                assertEquals("Box",text(GOAT,box));assertEquals(7,box.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertSame(box,graph.linkageTypedef(actual).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void pointerFirstAndGroupedDirectFirstDoNotInventLinkageName() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("typedef struct{} *P, Box, Other; Box b; P p;",
                "typedef struct{} *P, (Box), Other; Box b; P p;",
                "typedef struct{} (*P), (Box), Other; Box b; P p;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var box=find(graph,"Box");final var p=find(graph,"P");
                    final var actual=specifier(graph,box);final var canonical=anchor(graph,actual);
                    assertEquals(ComputedType.Kind.POINTER,type(graph,p).kind());
                    assertEquals(Set.of(canonical),targets(graph,type(graph,p),Relation.TYPE_ELEMENT));
                    assertSame(canonical,type(graph,box));assertSame(canonical,type(graph,find(graph,"Other")));
                    assertSame(canonical,type(graph,find(graph,"b")));assertSame(type(graph,p),type(graph,find(graph,"p")));
                    assertEquals(Set.of(box),targets(graph,actual,Relation.LINKAGE_TYPEDEF));
                    assertSame(box,graph.linkageTypedef(actual).orElseThrow());
                }
            }
        }
    }

    @Test
    void earlierArrayAndReferenceAliasesAreNotLinkageNames() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("typedef struct{} Array[2], Box, Other; Box b; Array a;",
                "typedef struct{} &Ref, Box, Other; Box b;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var box=find(graph,"Box");final var actual=specifier(graph,box);
                    final var canonical=anchor(graph,actual);
                    final var prior=group(graph,box).declarators().getFirst();
                    assertEquals(source.contains("Array")?ComputedType.Kind.ARRAY:ComputedType.Kind.REFERENCE,type(graph,prior).kind());
                    assertEquals(Set.of(canonical),targets(graph,type(graph,prior),Relation.TYPE_ELEMENT));
                    assertSame(canonical,type(graph,box));assertSame(canonical,type(graph,find(graph,"Other")));
                    assertSame(box,graph.linkageTypedef(actual).orElseThrow());
                }
            }
        }
    }

    @Test
    void macroHiddenKeyOrEarlierModifierRemainsUnprovedAndConflictingAliasNamesDoNotClaimLinkage() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("#define KEY struct\ntypedef KEY{} Box; Box b;",
                "#define POINTER *\ntypedef struct{} POINTER P, Box; Box b;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var box=find(graph,"Box");final var actual=specifier(graph,box);
                    assertTrue(graph.anonymousClassType(actual).isEmpty());assertTrue(graph.linkageTypedef(actual).isEmpty());
                    assertTrue(targets(graph,box,Relation.HAS_TYPE).isEmpty());assertTrue(targets(graph,find(graph,"b"),Relation.HAS_TYPE).isEmpty());
                }
            }
            for(final Graph graph:variants(parser.parse("typedef struct{} Box; typedef struct{} Box; Box b;"))) {
                final var specs=graph.treeNodes().stream().filter(CppAnonymousClassSpecifier.class::isInstance)
                    .map(CppAnonymousClassSpecifier.class::cast).toList();
                assertEquals(2,specs.size());assertNotSame(anchor(graph,specs.getFirst()),anchor(graph,specs.getLast()));
                for(final var actual:specs) assertTrue(graph.linkageTypedef(actual).isEmpty());
                assertTrue(targets(graph,find(graph,"b"),Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    @Test
    void cvAndPointerOnlyAnonymousTypesHaveNoLinkageTypedef() throws Exception {
        final String source="typedef struct{} *Only; Only p; typedef const struct{} CV; extern CV c; "
            +"static volatile union{int n;} u; extern const struct{} v;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var only=find(graph,"Only");final var cv=find(graph,"CV");
                final var u=find(graph,"u");final var v=find(graph,"v");
                for(final var decl:List.of(only,cv,u,v)) {
                    final var actual=specifier(graph,decl);final var base=anchor(graph,actual);
                    assertTrue(graph.linkageTypedef(actual).isEmpty());assertTrue(targets(graph,actual,Relation.LINKAGE_TYPEDEF).isEmpty());
                    final var typed=type(graph,decl);
                    if(decl==only) {
                        assertEquals(ComputedType.Kind.POINTER,typed.kind());
                        assertEquals(Set.of(base),targets(graph,typed,Relation.TYPE_ELEMENT));
                    } else {
                        assertEquals(decl==u?CvQualifiers.VOLATILE:CvQualifiers.CONST,typed.qualifiers());
                        assertEquals(Set.of(base),targets(graph,typed,Relation.TYPE_UNQUALIFIED));
                        assertEquals(Set.of(actual),targets(graph,typed,Relation.TYPE_DECLARATION));
                    }
                }
                assertSame(type(graph,only),type(graph,find(graph,"p")));
                assertSame(type(graph,cv),type(graph,find(graph,"c")));
            }
        }
    }

    @Test
    void sameSpellingInDisjointBlocksAndUnitsDoesNotUnifyAnonymousBodies() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final var source=List.of(new StringSource("first.cpp","void f(){typedef struct{} A; A a;} void g(){typedef struct{} A; A b;}"),
                new StringSource("second.cpp","typedef struct{} A; A c;"));
            for(final Graph graph:variants(parser.parseProject(source))) {
                final var a=find(graph,"a");final var b=find(graph,"b");final var c=find(graph,"c");
                assertNotSame(type(graph,a),type(graph,b));assertNotSame(type(graph,a),type(graph,c));assertNotSame(type(graph,b),type(graph,c));
                for(final var use:List.of(a,b,c)) {
                    final var alias=assertInstanceOf(Declarator.class,targets(graph,group(graph,use).typeIdentifier().orElseThrow(),Relation.REFERS_TO).iterator().next());
                    assertSame(type(graph,use),type(graph,alias));
                    final var actual=specifier(graph,alias);
                    assertSame(type(graph,use),anchor(graph,actual));assertSame(alias,graph.linkageTypedef(actual).orElseThrow());
                }
            }
        }
    }

    @Test
    void actualAliasNeverBecomesElaboratedClassName() throws Exception {
        final String source="typedef struct{} Box; struct Box* bad; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var bad=find(graph,"bad");final var alias=group(graph,bad).typeIdentifier().orElseThrow();
                assertTrue(targets(graph,alias,Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph,bad,Relation.HAS_TYPE).isEmpty());assertTrue(graph.identifierDeclarationClaims().isEmpty());
                final var error=DiagnosticCollector.collect(graph).getFirst();
                assertEquals(1,DiagnosticCollector.collect(graph).size());
                assertEquals(DiagnosticCodes.INVALID_ELABORATED_ALIAS,error.code());assertEquals(List.of("Box","struct"),error.parameters());
                assertEquals("Box",text(source,error));assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                assertEquals(ComputedType.Kind.CLASS,type(graph,find(graph,"Box")).kind());
            }
        }
    }

    @Test
    void importedClaimCannotOverrideFirstActualDirectAliasOrCanonicalType() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final var original=parser.parse("typedef struct{} *P, Box, Other; typedef struct{} Foreign;");
            final var actual=specifier(original,find(original,"Box"));
            final var box=find(original,"Box");final var p=find(original,"P");final var other=find(original,"Other");
            final var foreign=find(original,"Foreign");final var base=type(original,box);
            final var noClaim=copy(original,(node,edge)->edge.relation()!=Relation.LINKAGE_TYPEDEF || node!=actual);
            for(final var alternate:List.of(p,other,foreign)) {
                final var forged=copy(noClaim.create(),(node,edge)->true).addEdge(actual,alternate,Relation.LINKAGE_TYPEDEF).create();
                assertNoLinkageOnReadback(forged,"Box");
            }
            assertNoLinkageOnReadback(noClaim.create(),"Box");
            assertNoLinkageOnReadback(copy(original,(node,edge)->true).addEdge(actual,other,Relation.LINKAGE_TYPEDEF).create(),"Box");
            final var duplicate=copy(original,(node,edge)->true).addEdge(new ComputedType(ComputedType.Kind.CLASS),actual,Relation.TYPE_DECLARATION).create();
            assertNoLinkageOnReadback(duplicate,"Box");
            for(final Graph graph:variants(duplicate)) assertTrue(graph.anonymousClassType(specifier(graph,find(graph,"Box"))).isEmpty());
            assertNoLinkageOnReadback(copy(original,(node,edge)->node!=box || edge.relation()!=Relation.HAS_TYPE)
                .addEdge(box,type(original,foreign),Relation.HAS_TYPE).create(),"Box");
            assertNoLinkageOnReadback(copy(original,(node,edge)->node!=base || edge.relation()!=Relation.TYPE_DECLARATION)
                .addEdge(base,specifier(original,foreign),Relation.TYPE_DECLARATION).create(),"Box");
        }
    }

    @Test
    void duplicateOrForgedDeclarationOrderInImportedSyntaxIsNotAuthority() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("typedef struct{} (*P), (Box), Other;");
            final var box=find(graph,"Box");final var other=find(graph,"Other");
            final int ordinal=other.property(Properties.TOKEN_ORDINAL).orElseThrow();
            final int boundary=other.property(Properties.DECLARATION_ORDER).orElseThrow();
            final String serialized=GraphSerializer.serialize(graph);
            final String forged=serialized.replace("\"tokenOrdinal\": "+ordinal,"\"tokenOrdinal\": "+box.property(Properties.TOKEN_ORDINAL).orElseThrow())
                .replace("\"declarationOrder\": "+boundary,"\"declarationOrder\": "+box.property(Properties.DECLARATION_ORDER).orElseThrow());
            assertNotEquals(serialized,forged);
            final var restored=GraphDeserializer.deserializeOrThrow(forged);
            assertEquals(find(restored,"Box").property(Properties.TOKEN_ORDINAL),find(restored,"Other").property(Properties.TOKEN_ORDINAL));
            final var actual=specifier(restored,find(restored,"Box"));
            assertTrue(restored.anonymousClassType(actual).isEmpty());assertTrue(restored.linkageTypedef(actual).isEmpty());
        }
    }

    @Test
    void forgedPhysicalDeclarationOffsetCannotAuthorizeReadbackOrReanalysis() throws Exception {
        try(var full=new Parser(Language.CPP03);
            var prepared=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build());
            var workers=Executors.newSingleThreadExecutor()) {
            for(final String source:List.of("typedef struct{} *P, Box, Other;",
                "typedef struct{} (*P), (Box), Other;",
                "typedef struct{} Array[2], Box, Other;")) {
                final Graph original=full.parse(source);
                final var box=find(original,"Box");final var actual=specifier(original,box);
                assertSame(box,original.linkageTypedef(actual).orElseThrow());
                for(final String alteredName:List.of("Box",group(original,box).declarators().getFirst().name())) {
                    final Graph forged=forgedOffset(original,alteredName);
                    final var forgedSpec=specifier(forged,find(forged,"Box"));
                    assertTrue(forged.anonymousClassType(forgedSpec).isEmpty());
                    assertTrue(forged.linkageTypedef(forgedSpec).isEmpty());
                    final Graph malformed=forgedOffset(prepared.parse(source),alteredName);
                    final var malformedSpec=specifier(malformed,find(malformed,"Box"));
                    final var checked=GraphPassGroup.run(malformed,List.of(new DeclarationTypePass()),workers);
                    assertTrue(targets(checked,malformedSpec,Relation.HAS_TYPE).isEmpty());
                    assertTrue(checked.incoming(malformedSpec,Relation.TYPE_DECLARATION).isEmpty());
                    assertTrue(checked.linkageTypedef(malformedSpec).isEmpty());
                }
            }
        }
    }

    private static Graph forgedOffset(final Graph original,final String name) throws Exception {
        final var decl=find(original,name);
        final int offset=original.property(decl,Properties.DECLARATION_OFFSET).orElseThrow();
        final int bad=decl.fragment().orElseThrow().begin().offset()+1;
        assertNotEquals(offset,bad);
        final String wire=GraphSerializer.serialize(original);
        final String forged=wire.replace("\"declarationOffset\": "+offset,"\"declarationOffset\": "+bad);
        assertNotEquals(wire,forged);
        final Graph restored=GraphDeserializer.deserializeOrThrow(forged);
        assertEquals(bad,restored.property(find(restored,name),Properties.DECLARATION_OFFSET).orElseThrow());
        return restored;
    }

    @Test
    void malformedOwnerAndEarlierOmissionCannotCreateAnIdentityOnReanalysis() throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build());
            var workers=Executors.newSingleThreadExecutor()) {
            final Graph original=parser.parse("typedef struct{int v;} *P, Box, Other;");
            final var box=find(original,"Box");final var actual=specifier(original,box);final var p=find(original,"P");
            final var inner=original.scope(actual).orElseThrow();
            final var valid=GraphPassGroup.run(original,List.of(new DeclarationTypePass()),workers);
            assertSame(box,valid.linkageTypedef(actual).orElseThrow());
            for(final Graph mutated:List.of(copy(original,(node,edge)->edge.relation()!=Relation.DECLARES || edge.node()!=p).create(),
                copy(original,(node,edge)->true).addEdge(inner,p,Relation.DECLARES).create(),
                copy(original,(node,edge)->node!=inner || edge.relation()!=Relation.PARENT_SCOPE).create(),
                copy(original,(node,edge)->true).addEdge(inner,actual,Relation.DECLARES).create())) {
                for(final Graph graph:variants(mutated)) {
                    final var current=find(graph,"Box");final var specifier=specifier(graph,current);
                    final var analyzed=GraphPassGroup.run(graph,List.of(new DeclarationTypePass()),workers);
                    assertTrue(targets(analyzed,current,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(analyzed,specifier,Relation.HAS_TYPE).isEmpty());
                    assertTrue(analyzed.incoming(specifier,Relation.TYPE_DECLARATION).isEmpty());
                    assertTrue(analyzed.linkageTypedef(specifier).isEmpty());
                }
            }
        }
    }


    private static void assertNoLinkageOnReadback(final Graph graph, final String alias) throws Exception {
        for(final Graph variant:variants(graph)) assertTrue(variant.linkageTypedef(specifier(variant,find(variant,alias))).isEmpty());
    }
    private static Graph.Builder copy(final Graph graph, final BiPredicate<Node,Edge> include) {
        final var builder=Graph.builder().setRoot(graph.root());
        for(final var node:graph.nodes()) {
            for(final var edge:graph.edges(node)) if(include.test(node,edge)) builder.addEdge(node,edge);
            for(final var e:graph.properties(node).entrySet()) if(node.property(e.getKey()).isEmpty()) add(builder,node,e.getKey(),e.getValue());
        }
        return builder;
    }
    private static <T> void add(final Graph.Builder builder, final Node node, final Property<T> key, final Object value) {
        builder.addProperty(node,key,key.valueType().cast(value));
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static Set<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge->edge.relation()==relation).map(Edge::node).collect(java.util.stream.Collectors.toSet());
    }
    private static Declarator find(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(node->node.name().equals(name)).findFirst().orElseThrow();
    }
    private static Declaration group(final Graph graph, final Declarator decl) {
        return assertInstanceOf(Declaration.class,graph.parent(decl).orElseThrow());
    }
    private static CppAnonymousClassSpecifier specifier(final Graph graph, final Declarator decl) {
        return group(graph,decl).classSpecifier().orElseThrow();
    }
    private static ComputedType type(final Graph graph, final Node node) {
        final var types=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,types.size(),node.toString());
        return assertInstanceOf(ComputedType.class,types.iterator().next());
    }
    private static ComputedType anchor(final Graph graph, final CppAnonymousClassSpecifier actual) {
        final var base=type(graph,actual);
        assertEquals(ComputedType.Kind.CLASS,base.kind());assertEquals(CvQualifiers.NONE,base.qualifiers());
        assertSame(base,graph.anonymousClassType(actual).orElseThrow());
        assertEquals(Set.of(actual),targets(graph,base,Relation.TYPE_DECLARATION));
        assertTrue(graph.property(actual,Properties.NAME).isEmpty());assertTrue(graph.property(actual,Properties.TYPE_NAME).isEmpty());
        assertTrue(graph.incoming(actual,Relation.DECLARES).isEmpty());return base;
    }
    private static String text(final String source,final Node node) {
        final var f=node.fragment().orElseThrow();return source.substring(f.begin().offset(),f.end().offset());
    }
}
