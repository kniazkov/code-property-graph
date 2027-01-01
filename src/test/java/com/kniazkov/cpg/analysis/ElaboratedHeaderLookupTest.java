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
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ElaboratedHeaderLookupTest {
    private static final String KNOWN="class Known; void f(class Known*p,struct Known*,Known* later); class Known* result();";

    @Test
    void actualKnownHeaderSlotsAndResultUseSameCanonicalPointer() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph original=parser.parse(KNOWN);
            for(final Graph g:List.of(original,readback(original))) {
                final var unit=(TranslationUnit)g.root();final var clazz=unit.classes().getFirst();
                final var f=unit.functions().getFirst();final var result=unit.functions().getLast();
                final var pointer=type(g,f.parameters().getFirst());
                for(final Parameter p:f.parameters()) {
                    assertEquals(List.of(clazz),targets(g,p.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                    assertSame(pointer,type(g,p));
                }
                assertSame(pointer,type(g,result));assertEquals(List.of(clazz),targets(g,result.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(List.of(type(g,clazz)),targets(g,pointer,Relation.TYPE_ELEMENT));
                assertTrue(g.functionType(f).isPresent());assertTrue(g.functionType(result).isPresent());
                assertTrue(g.identifierDeclarationClaims().isEmpty());assertTrue(DiagnosticCollector.collect(g).isEmpty());
                assertTrue(f.parameters().get(1).name().isEmpty());assertTrue(g.incoming(f.parameters().get(1),Relation.DECLARES).isEmpty());
            }
            final Graph union=parser.parse("union U; union U* ok(union U*);");final var u=(TranslationUnit)union.root();final var f=u.functions().getFirst();
            assertSame(type(union,f),type(union,f.parameters().getFirst()));assertEquals(List.of(u.classes().getFirst()),targets(union,f.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
        }
    }

    @Test
    void earlierActualB3ObjectAnchorRemainsCanonicalThroughHeaderAndLaterBody() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph original=parser.parse("struct A* first; void f(class A*p,A* later); class A* result(); struct A{}; A obj;");
            for(final Graph g:List.of(original,readback(original))) {
                final var unit=(TranslationUnit)g.root();final var first=(Declaration)unit.declarations().getFirst();final Identifier anchor=first.typeIdentifier().orElseThrow();
                assertEquals(List.of(anchor),g.identifierDeclarationClaims());final var f=unit.functions().getFirst();final var result=unit.functions().getLast();
                assertSame(type(g,first.declarators().getFirst()),type(g,f.parameters().getFirst()));assertSame(type(g,f.parameters().getFirst()),type(g,result));
                assertEquals(List.of(anchor),targets(g,f.parameters().getFirst().typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(List.of(anchor),targets(g,result.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertSame(type(g,anchor),type(g,unit.classes().getFirst()));assertSame(type(g,anchor),type(g,((Declaration)unit.declarations().getLast()).declarators().getFirst()));
            }
        }
    }

    @Test
    void aliasAndWrongKeyAreExactErrorsWithoutOrdinaryFallback() throws Exception {
        final String source="typedef int I; void f(class I*); union U; class U* result(); I* ordinary; U* ok;";
        try(var parser=new Parser(Language.CPP03)) {
            final Graph g=parser.parse(source);final var unit=(TranslationUnit)g.root();final var f=unit.functions().getFirst();final var result=unit.functions().getLast();
            final var errors=DiagnosticCollector.collect(g);assertEquals(2,errors.size());
            for(final var expected:List.of(Map.entry(DiagnosticCodes.INVALID_ELABORATED_ALIAS,f.parameters().getFirst().typeIdentifier().orElseThrow()),Map.entry(DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY,result.typeIdentifier().orElseThrow()))) {
                final var diag=errors.stream().filter(d->d.code().equals(expected.getKey())).findFirst().orElseThrow();
                assertEquals(expected.getValue().fragment().orElseThrow().begin(),diag.fragment().orElseThrow().begin());
                assertTrue(targets(g,expected.getValue(),Relation.REFERS_TO).isEmpty());
            }
            assertTrue(targets(g,f.parameters().getFirst(),Relation.HAS_TYPE).isEmpty());assertTrue(targets(g,result,Relation.HAS_TYPE).isEmpty());
            assertTrue(g.identifierDeclarationClaims().isEmpty());assertTrue(g.functionType(f).isEmpty());assertTrue(g.functionType(result).isEmpty());
            assertEquals(ComputedType.Kind.POINTER,type(g,((Declaration)unit.declarations().get(4)).declarators().getFirst()).kind());
            assertEquals(ComputedType.Kind.POINTER,type(g,((Declaration)unit.declarations().get(5)).declarators().getFirst()).kind());
        }
    }

    @Test
    void exactEarlierNonTypeSlotSkippedOnlyForMarkedTypeAndUnnamedBuiltinSafe() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph g=parser.parse("class C; class C* f(int C,class C*p,C* ordinary); void h(int,class C*,const struct C*);");
            final var unit=(TranslationUnit)g.root();final var clazz=unit.classes().getFirst();final var f=unit.functions().getFirst();final var h=unit.functions().getLast();
            assertEquals(List.of(clazz),targets(g,f.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertEquals(List.of(clazz),targets(g,f.parameters().get(1).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertTrue(targets(g,f.parameters().getLast().typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
            assertTrue(targets(g,f.parameters().getLast(),Relation.HAS_TYPE).isEmpty());
            assertEquals(Set.of(g.scope(f).orElseThrow()),g.incoming(f.parameters().getFirst(),Relation.DECLARES));
            assertTrue(h.parameters().stream().allMatch(p->g.incoming(p,Relation.DECLARES).isEmpty()));
            assertEquals(List.of(clazz),targets(g,h.parameters().get(1).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertEquals(List.of(clazz),targets(g,h.parameters().getLast().typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertTrue(g.functionType(h).isPresent());
        }
    }

    @Test
    void possibleEarlierHeaderIntroductionBlocksOnlyRelevantLaterMarkedOrObjectOccurrence() throws Exception {
        try(var parser=new Parser(Language.CPP03);
            var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            for(final String source:List.of("void f(class P*); class P; void g(class P*);", "void f(class P*); struct P*object; void g(class P*);",
                "void f(class P*); class P{}; struct P*object; void g(class P*);", "void f(class P*){struct P* local;} struct P*object;")) {
                final Graph g=GraphPassGroup.run(GraphPassGroup.run(ordinary(raw.parse(source),workers),
                    List.of(new IntroducedClassDeclarationPass(false)),workers),List.of(new NameLookupPass()),workers);
                assertTrue(g.identifierDeclarationClaims().isEmpty(),source);
                for(final Function f:((TranslationUnit)g.root()).functions()) {
                    for(final Parameter p:f.parameters()) assertTrue(targets(g,p.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty(),source);
                }
                for(final Node node:g.treeNodes()) if(node instanceof Declaration group && group.elaboratedClassKey().isPresent()) {
                    assertTrue(targets(g,group.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty(),source);
                }
                final Graph published=parser.parse(source);
                final Identifier first=((TranslationUnit)published.root()).functions().getFirst().parameters().getFirst().typeIdentifier().orElseThrow();
                assertEquals(List.of(first),published.identifierDeclarationClaims(),source);
                assertTrue(ClassNameIndex.verifiedIntroducedOccurrence(published,first));
                assertTrue(targets(published,first,Relation.REFERS_TO).isEmpty());
                for(final Function f:((TranslationUnit)published.root()).functions()) {
                    for(final Parameter p:f.parameters()) {
                        final Identifier token=p.typeIdentifier().orElseThrow();
                        if(token!=first) {
                            final var refs=targets(published,token,Relation.REFERS_TO);
                            assertEquals(1,refs.size(),source);assertSame(first,ClassNameIndex.anchor(published,refs.getFirst()),source);
                        }
                    }
                }
                for(final Node node:published.treeNodes()) if(node instanceof Declaration group && group.elaboratedClassKey().isPresent()) {
                    final var refs=targets(published,group.typeIdentifier().orElseThrow(),Relation.REFERS_TO);
                    assertEquals(1,refs.size(),source);
                    assertSame(first,ClassNameIndex.anchor(published,refs.getFirst()),source);
                }
            }
            final Graph good=parser.parse("struct P* first; void f(class P*); struct P* later; struct Q* other;");
            assertEquals(2,good.identifierDeclarationClaims().size());assertEquals(List.of(good.identifierDeclarationClaims().stream().filter(i->i.name().equals("P")).findFirst().orElseThrow()),targets(good,((TranslationUnit)good.root()).functions().getFirst().parameters().getFirst().typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            final Graph known=parser.parse("class P; void f(class P*); struct P* later; typedef int I; void h(class I*); typedef int J; struct J* invalid;");
            assertTrue(known.identifierDeclarationClaims().isEmpty());assertEquals(List.of(((TranslationUnit)known.root()).classes().getFirst()),targets(known,((Declaration)((TranslationUnit)known.root()).declarations().get(2)).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
        }
    }

    @Test
    void invalidOwnerOrderMetadataAndHiddenMacroRemainUnknownNoAuthority() throws Exception {
        try(var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());var parser=new Parser(Language.CPP03);
            var workers=Executors.newSingleThreadExecutor()) {
            final Graph syntax=raw.parse("class C; void f(class C*,class C*);");final var f=((TranslationUnit)syntax.root()).functions().getFirst();
            final var first=f.parameters().getFirst().typeIdentifier().orElseThrow();final var second=f.parameters().getLast().typeIdentifier().orElseThrow();
            final var forged=new Identifier(second.fragment().orElseThrow(),"C",new NameOrder(first.property(Properties.TOKEN_ORDINAL).orElseThrow(),null));
            final Graph damaged=GraphTreeReplacer.replace(syntax,Map.of(second,forged)).orElseThrow();
            final Graph badOrder=ordinary(damaged,workers);assertEquals(ElaboratedLookup.State.UNKNOWN,ElaboratedLookup.prove(badOrder,((TranslationUnit)badOrder.root()).functions().getFirst().parameters().getLast().typeIdentifier().orElseThrow(),new UnresolvedNameShadows(badOrder)).state());
            final Graph graph=ordinary(syntax,workers);final var owner=graph.scope((TranslationUnit)graph.root()).orElseThrow();
            final Graph badOwner=graph.edit().addEdge(graph.scope(f).orElseThrow(),f,Relation.DECLARES).create();
            assertEquals(ElaboratedLookup.State.UNKNOWN,ElaboratedLookup.prove(badOwner,first,new UnresolvedNameShadows(badOwner)).state());
            final Graph claimed=graph.edit().addEdge(owner,first,Relation.DECLARES).addProperty(first,Properties.DECLARATION_KIND,DeclarationKind.TYPE_DECLARATION.name())
                .addProperty(first,Properties.DECLARATION_ORDER,first.property(Properties.TOKEN_ORDINAL).orElseThrow()+1).create();
            assertFalse(new UnresolvedNameShadows(claimed).occurrences().accepted(first));
            assertEquals(ElaboratedLookup.State.UNKNOWN,ElaboratedLookup.prove(claimed,first,new UnresolvedNameShadows(claimed)).state());
            final Graph future=parser.parse("#define KEY class\nclass C; void f(class C*); void g(KEY C*);");
            final var functions=((TranslationUnit)future.root()).functions();
            assertFalse(targets(future,functions.getFirst().parameters().getFirst().typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
            assertTrue(targets(future,functions.getLast().parameters().getFirst().typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
            for(final String source:List.of("#define KEY class\nclass C; void f(KEY C*);","#define NAME C\nclass C; void f(class NAME*);")) {
                final Graph g=parser.parse(source);final var p=((TranslationUnit)g.root()).functions().getFirst().parameters().getFirst();
                assertTrue(p.elaboratedClassKey().isPresent());assertTrue(targets(g,p.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());assertTrue(targets(g,p,Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    @Test
    void selectedPrerequisitesRemainExactAndForeignUnitsDoNotSupplyProof() throws Exception {
        for(final var mode:List.of(AnalysisResult.DECLARATIONS,AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.CFG,AnalysisResult.SCOPES)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                final Graph g=parser.parse(KNOWN);final var p=((TranslationUnit)g.root()).functions().getFirst().parameters().getFirst();final var token=p.typeIdentifier().orElseThrow();
                assertTrue(g.identifierDeclarationClaims().isEmpty());assertEquals(mode==AnalysisResult.REFERS_TO||mode==AnalysisResult.HAS_TYPE,!targets(g,token,Relation.REFERS_TO).isEmpty(),mode.name());
                assertEquals(mode==AnalysisResult.HAS_TYPE,!targets(g,p,Relation.HAS_TYPE).isEmpty(),mode.name());
            }
        }
        try(var parser=new Parser(Language.CPP03)) {
            final Graph g=parser.parseProject(List.of(new StringSource("a.cpp","class P;"),new StringSource("b.cpp","void f(class P*);")));
            final var p=((Project)g.root()).translationUnits().getLast().functions().getFirst().parameters().getFirst();assertTrue(targets(g,p.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
        }
    }

    private static Graph ordinary(final Graph raw,final java.util.concurrent.ExecutorService workers) throws Exception {
        return GraphPassGroup.run(GraphPassGroup.run(raw,List.of(new ScopePass()),workers),List.of(new DeclarationPass(false)),workers);
    }
    private static Graph readback(final Graph graph) throws Exception {return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));}
    private static List<Node> targets(final Graph graph,final Node source,final Relation relation) {return graph.edges(source).stream().filter(e->e.relation()==relation).map(e->e.node()).toList();}
    private static ComputedType type(final Graph g,final Node n) {return assertInstanceOf(ComputedType.class,targets(g,n,Relation.HAS_TYPE).getFirst());}
}
