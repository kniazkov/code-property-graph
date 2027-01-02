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
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MemberTypedefWitnessTest {
    private static final String GOAT="struct S { typedef struct B B; B* field; }; B* outside; struct B {};\n";

    @Test
    void actualGoatSiteIsIndependentOfFutureDefinitionAndPublishesNothing() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final Declaration group=marked(graph).getFirst();
                final Identifier token=group.typeIdentifier().orElseThrow();
                final Declarator alias=group.declarators().getFirst();
                final String before=GraphSerializer.serialize(graph);
                final var site=assertNotNullSite(graph,token);
                assertSame(group,site.group());assertSame(alias,site.alias());assertSame(token,site.token());
                assertSame(graph.root(),site.outer());assertSame(graph.scope(graph.root()).orElseThrow(),site.outside());
                assertSame(graph.parent(group).orElseThrow(),site.clazz());
                assertSame(graph.scope(site.clazz()).orElseThrow(),site.inside());
                assertNotSame(site.outside(),site.inside());
                assertEquals(0,site.outerIndex());assertEquals(0,site.memberIndex());
                assertEquals("struct",site.key());assertEquals(GOAT.indexOf("B B")+1,site.nameEnd());
                assertEquals(6,site.boundary());
                assertEquals(5,token.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(6,alias.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(Set.of(site.inside()),graph.incoming(alias,Relation.DECLARES));
                assertWithheld(graph,group);
                assertFalse(ClassNameIndex.verifiedIntroducedOccurrence(graph,token));
                assertEquals(before,GraphSerializer.serialize(graph));
            }
        }
    }

    @Test
    void directBlockUsesItsActualNearestOuterScopeAndSeparatesSiblingSites() throws Exception {
        final String source="struct B{}; void f(){ {struct S{typedef struct B Alias;}; struct B* p;} {struct T{typedef struct B Other;};} int tail;}";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final List<Declaration> groups=marked(graph);
                assertEquals(2,groups.size());
                final var first=assertNotNullSite(graph,groups.getFirst().typeIdentifier().orElseThrow());
                final var second=assertNotNullSite(graph,groups.getLast().typeIdentifier().orElseThrow());
                assertInstanceOf(Block.class,first.outer());assertInstanceOf(Block.class,second.outer());
                assertNotSame(first.outer(),second.outer());assertNotSame(first.outside(),second.outside());
                assertNotSame(graph.scope(graph.root()).orElseThrow(),first.outside());
                assertEquals("Alias",first.alias().name());assertEquals("Other",second.alias().name());
                for(final var group:groups) assertWithheld(graph,group);
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            }
        }
    }

    @Test
    void precedingInlineMemberAndClassStructUnionCvFormsRemainWrittenDistinctSites() throws Exception {
        final String source="struct S { typedef struct A {} A; typedef class B Alias; typedef const struct C Other; typedef union U volatile Item; }; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final List<Declaration> groups=marked(graph);assertEquals(3,groups.size());
                final List<MemberTypedefWitness.Site> sites=groups.stream().map(g->assertNotNullSite(graph,g.typeIdentifier().orElseThrow())).toList();
                assertEquals(List.of(1,2,3),sites.stream().map(MemberTypedefWitness.Site::memberIndex).toList());
                assertEquals(List.of("class","struct","union"),sites.stream().map(MemberTypedefWitness.Site::key).toList());
                assertTrue(groups.get(1).isConst());assertTrue(groups.get(2).isVolatile());
                assertEquals(List.of("B","C","U"),sites.stream().map(site->site.token().name()).toList());
                assertEquals(List.of("Alias","Other","Item"),sites.stream().map(site->site.alias().name()).toList());
                for(final var group:groups) assertWithheld(graph,group);
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void onlyPreparedDeclarationProductsCanProveActualSite() throws Exception {
        for(final var mode:List.of(AnalysisResult.SCOPES,AnalysisResult.DIAGNOSTICS,
            AnalysisResult.DECLARATIONS,AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.CFG)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                for(final Graph graph:variants(parser.parse(GOAT))) {
                    final var group=marked(graph).getFirst();final var token=group.typeIdentifier().orElseThrow();
                    final boolean declared=mode==AnalysisResult.DECLARATIONS || mode==AnalysisResult.REFERS_TO || mode==AnalysisResult.HAS_TYPE;
                    assertEquals(declared,MemberTypedefWitness.actual(graph,token)!=null,mode.name());
                    assertWithheld(graph,group);
                }
            }
        }
    }

    @Test
    void forgedOmittedAndAdditionalOwnerClaimsCannotChooseTheSite() throws Exception {
        final String source="struct Other{}; struct S { typedef struct B Alias; }; int tail;";
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build())) {
            final Graph original=parser.parse(source);
            final Declaration group=marked(original).getFirst();final Identifier token=group.typeIdentifier().orElseThrow();
            final var site=assertNotNullSite(original,token);
            final Scope foreign=original.scope(((TranslationUnit)original.root()).classes().getFirst()).orElseThrow();
            for(final String damage:List.of("missingAlias","foreignAlias","duplicateAlias","missingClass","foreignClass",
                "missingParentScope","foreignParentScope","duplicateScope","partialTokenClaim","wrongTokenOwner","wrongTokenOrder","wrongTokenOffset","selfReference","claimedWithReference")) {
                final Graph.Builder b=Graph.builder().setRoot(original.root());
                for(final Node node:original.nodes()) {
                    for(final var edge:original.edges(node)) {
                        if(edge.relation()==Relation.DECLARES
                            && (edge.node()==site.alias() && List.of("missingAlias","foreignAlias").contains(damage)
                                || edge.node()==site.clazz() && List.of("missingClass","foreignClass").contains(damage))) continue;
                        if(node==site.inside() && edge.relation()==Relation.PARENT_SCOPE
                            && List.of("missingParentScope","foreignParentScope").contains(damage)) continue;
                        b.addEdge(node,edge);
                    }
                    for(final var p:original.properties(node).entrySet()) if(node.property(p.getKey()).isEmpty())
                        add(b,node,p.getKey(),p.getValue());
                }
                switch(damage) {
                    case "foreignAlias","duplicateAlias" -> b.addEdge(foreign,site.alias(),Relation.DECLARES);
                    case "foreignClass" -> b.addEdge(foreign,site.clazz(),Relation.DECLARES);
                    case "foreignParentScope" -> b.addEdge(site.inside(),foreign,Relation.PARENT_SCOPE);
                    case "duplicateScope" -> b.addEdge(site.clazz(),foreign,Relation.HAS_SCOPE);
                    case "partialTokenClaim" -> b.addEdge(site.outside(),token,Relation.DECLARES);
                    case "wrongTokenOffset" -> b.addProperty(token,Properties.DECLARATION_OFFSET,site.nameEnd()-1);
                    case "selfReference" -> b.addEdge(token,token,Relation.REFERS_TO);
                    case "wrongTokenOwner","wrongTokenOrder","claimedWithReference" -> {
                        b.addEdge(damage.equals("wrongTokenOwner")?foreign:site.outside(),token,Relation.DECLARES);
                        b.addProperty(token,Properties.DECLARATION_KIND,DeclarationKind.TYPE_DECLARATION.name());
                        b.addProperty(token,Properties.DECLARATION_ORDER,site.boundary()+(damage.equals("wrongTokenOrder")?1:0));
                        if(damage.equals("claimedWithReference")) b.addEdge(token,site.clazz(),Relation.REFERS_TO);
                    }
                    default -> { }
                }
                for(final Graph graph:variants(b.create())) {
                    final var actual=marked(graph).getFirst().typeIdentifier().orElseThrow();
                    assertNull(MemberTypedefWitness.actual(graph,actual),damage);
                    assertFalse(ClassNameIndex.verifiedIntroducedOccurrence(graph,actual));
                }
            }
            // Even a structurally consistent prepared claim is not an ABSENT
            // proof: this witness does not authenticate an introduction.
            final Graph prepared=original.edit().addEdge(site.outside(),token,Relation.DECLARES)
                .addProperty(token,Properties.DECLARATION_KIND,DeclarationKind.TYPE_DECLARATION.name())
                .addProperty(token,Properties.DECLARATION_ORDER,site.boundary()).create();
            for(final Graph graph:variants(prepared)) {
                final var actual=marked(graph).getFirst().typeIdentifier().orElseThrow();
                assertNotNullSite(graph,actual);assertFalse(ClassNameIndex.verifiedIntroducedOccurrence(graph,actual));
                assertTrue(targets(graph,actual,Relation.HAS_TYPE).isEmpty());assertTrue(targets(graph,actual,Relation.REFERS_TO).isEmpty());
            }
        }
    }

    @Test
    void contradictoryStoredKeyOrderAndPhysicalNameCannotProveSite() throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build())) {
            final Graph original=parser.parse(GOAT);final var group=marked(original).getFirst();
            final var token=group.typeIdentifier().orElseThrow();final var alias=group.declarators().getFirst();
            final String wire=GraphSerializer.serialize(original);
            for(final String changed:List.of(
                wire.replace("\"memberElaboratedTypedefKey\": \"struct\"","\"memberElaboratedTypedefKey\": \"union\""),
                wire.replace("\"tokenOrdinal\": "+token.property(Properties.TOKEN_ORDINAL).orElseThrow(),
                    "\"tokenOrdinal\": "+alias.property(Properties.TOKEN_ORDINAL).orElseThrow()),
                wire.replace("\"declSpecifierSpelling\": \"typedef struct B\"","\"declSpecifierSpelling\": \"typedef struct X\""),
                wire.replace("\"typeSpelling\": \"struct B\"","\"typeSpelling\": \"struct X\""))) {
                assertNotEquals(wire,changed);
                final Graph graph=GraphDeserializer.deserializeOrThrow(changed);
                assertNull(MemberTypedefWitness.actual(graph,marked(graph).getFirst().typeIdentifier().orElseThrow()));
            }
        }
    }

    @Test
    void multilineStoredAndPhysicalCoordinatesMustAgree() throws Exception {
        final String source="struct S {\n  typedef\n    const struct B\n    Alias;\n}; int tail;";
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build())) {
            final Graph original=parser.parse(source);
            for(final Graph graph:variants(original)) {
                final var site=assertNotNullSite(graph,marked(graph).getFirst().typeIdentifier().orElseThrow());
                final Fragment name=site.token().fragment().orElseThrow();
                assertEquals(3,name.begin().line());assertEquals(18,name.begin().column());
                assertEquals(source.indexOf("B"),name.begin().offset());
            }
            final String wire=GraphSerializer.serialize(original);
            final String changed=wire.replace("\"column\": 18","\"column\": 19");
            assertNotEquals(wire,changed);
            final Graph malformed=GraphDeserializer.deserializeOrThrow(changed);
            assertNull(MemberTypedefWitness.actual(malformed,marked(malformed).getFirst().typeIdentifier().orElseThrow()));
        }
    }

    @Test
    void macroQualifiedAndMalformedSyntaxNeverBecomesWitness() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("#define TYPE B\nstruct S{typedef struct TYPE Alias;}; int tail;",
                "struct S{typedef struct B* Alias;}; int tail;","struct S{typedef struct N::B Alias;}; int tail;",
                "struct S{typedef struct B Alias[1];}; int tail;","struct S{typedef enum E Alias;}; int tail;",
                "struct S{typedef struct B Alias; int ;}; int tail;",
                "namespace N{struct S{typedef struct B Alias;};} int tail;")) {
                final Graph graph=parser.parse(source);
                for(final Declaration g:marked(graph)) assertNull(MemberTypedefWitness.actual(graph,g.typeIdentifier().orElseThrow()),source);
                assertTrue(graph.identifierDeclarationClaims().isEmpty(),source);
            }
        }
    }

    private static MemberTypedefWitness.Site assertNotNullSite(final Graph graph, final Identifier token) {
        final var site=MemberTypedefWitness.actual(graph,token);assertNotNull(site,token.name());return site;
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static List<Declaration> marked(final Graph graph) {
        return graph.treeNodes().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .filter(g->g.memberElaboratedTypedefKey().isPresent())
            .sorted(java.util.Comparator.comparingInt(g->g.fragment().orElseThrow().begin().offset())).toList();
    }
    private static Declarator find(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d->d.name().equals(name)).findFirst().orElseThrow();
    }
    private static Set<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(e->e.relation()==relation).map(e->e.node()).collect(java.util.stream.Collectors.toSet());
    }
    private static ComputedType type(final Graph graph,final Node node) {
        final var targets=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,targets.size());
        return assertInstanceOf(ComputedType.class,targets.iterator().next());
    }
    private static void assertWithheld(final Graph graph,final Declaration group) {
        final var token=group.typeIdentifier().orElseThrow();final var alias=group.declarators().getFirst();
        assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());assertTrue(targets(graph,token,Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(graph,alias,Relation.HAS_TYPE).isEmpty());assertTrue(targets(graph,token,Relation.REFERS_TO).isEmpty());
        assertTrue(targets(graph,token,Relation.HAS_DIAGNOSTIC).isEmpty());
    }
    private static <T> void add(final Graph.Builder b,final Node node,final Property<T> key,final Object value) {
        b.addProperty(node,key,key.valueType().cast(value));
    }
}
