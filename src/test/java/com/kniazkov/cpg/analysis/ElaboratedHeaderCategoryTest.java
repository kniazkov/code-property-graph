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
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ElaboratedHeaderCategoryTest {
    @Test
    void actualOwnBodyAndLaterCallableChooseOnlyOriginalWrittenAlternative() throws Exception {
        final String source="void g(class Q*p){Q* inner;} Q* later; class R* result(); void h(){R* next;}";
        try(var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var parser=new Parser(Language.CPP03);var workers=Executors.newSingleThreadExecutor()) {
            final Graph syntax=raw.parse(source);
            final Function g=function(syntax,"g"),h=function(syntax,"h");
            final var own=assertInstanceOf(AmbiguousStatement.class,body(g).statements().getFirst());
            final var later=assertInstanceOf(AmbiguousStatement.class,body(h).statements().getFirst());
            final Graph chosen=CppAlternativeResolver.resolve(syntax,workers);
            assertSame(own.declarationAlternative(),body(function(chosen,"g")).statements().getFirst());
            assertSame(later.declarationAlternative(),body(function(chosen,"h")).statements().getFirst());
            assertTrue(chosen.nodes().stream().noneMatch(n->chosen.edges(n).stream().anyMatch(e->
                e.relation()==Relation.DECLARES||e.relation()==Relation.HAS_SCOPE||e.relation()==Relation.HAS_TYPE||e.relation()==Relation.REFERS_TO)));
            assertTrue(chosen.identifierDeclarationClaims().isEmpty());
            final Graph publicGraph=parser.parse(source);
            for(final Graph graph:List.of(publicGraph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(publicGraph)))) {
                final var inner=assertInstanceOf(Declaration.class,body(function(graph,"g")).statements().getFirst());
                final var next=assertInstanceOf(Declaration.class,body(function(graph,"h")).statements().getFirst());
                assertEquals(syntaxOf(own.declarationAlternative()),syntaxOf(inner));
                assertEquals(syntaxOf(later.declarationAlternative()),syntaxOf(next));
                final var q=function(graph,"g").parameters().getFirst();
                final var r=function(graph,"result");
                assertEquals(List.of(q.typeIdentifier().orElseThrow()),targets(graph,inner.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(List.of(r.typeIdentifier().orElseThrow()),targets(graph,next.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertSame(type(graph,q),type(graph,inner.declarators().getFirst()));
                assertSame(type(graph,r),type(graph,next.declarators().getFirst()));
                assertEquals(java.util.Set.of(graph.scope(body(function(graph,"h"))).orElseThrow()),
                    graph.incoming(next.declarators().getFirst(),Relation.DECLARES));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            assertInstanceOf(AmbiguousStatement.class,body(g).statements().getFirst());
        }
    }

    @Test
    void actualReturnAndMultipleSlotsReachNestedLexicalBlocks() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("class A* h(class B*){{A* a; B* b;} return 0;}");
            final Function h=function(graph,"h");
            final Block block=assertInstanceOf(Block.class,body(h).statements().getFirst());
            final Declaration a=assertInstanceOf(Declaration.class,block.statements().getFirst()),b=assertInstanceOf(Declaration.class,block.statements().getLast());
            assertEquals(List.of(h.typeIdentifier().orElseThrow()),targets(graph,a.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertEquals(List.of(h.parameters().getFirst().typeIdentifier().orElseThrow()),targets(graph,b.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertSame(type(graph,h),type(graph,a.declarators().getFirst()));
            assertSame(type(graph,h.parameters().getFirst()),type(graph,b.declarators().getFirst()));
            assertEquals(List.of(b.declarators().getFirst()),targets(graph,a.declarators().getFirst(),Relation.CFG_NEXT));
        }
    }

    @Test
    void nearestActualParameterLocalAndGlobalValueCategoriesRemainValues() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("void f(class P*q,int P){int x=1; P*x;}",
                "void f(class P*){int P=1; int x=2; P*x;}",
                "int P; void f(class P*){int x=1; P*x;}")) {
                final Graph graph=parser.parse(source);final Function f=function(graph,"f");
                assertInstanceOf(ExpressionStatement.class,body(f).statements().getLast(),source);
                final Variable value=graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .filter(v->v.name().equals("P")).findFirst().orElseThrow();
                final var ref=targets(graph,value,Relation.REFERS_TO);
                if(source.startsWith("int P;")) {
                    final var actual=graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                        .filter(item->item.name().equals("P")).findFirst().orElseThrow();
                    assertEquals(List.of(actual),ref);
                    assertSame(type(graph,actual),type(graph,value));
                    assertEquals(graph.incoming(graph.identifierDeclarationClaims().getFirst(),Relation.DECLARES),
                        graph.incoming(actual,Relation.DECLARES));
                    assertNotSame(type(graph,graph.identifierDeclarationClaims().getFirst()),type(graph,actual));
                } else {
                    assertEquals(1,ref.size());assertEquals("P",ref.getFirst().property(Properties.NAME).orElseThrow());
                    assertTrue(ref.getFirst() instanceof Parameter || ref.getFirst() instanceof Declarator);
                }
                assertEquals(1,graph.identifierDeclarationClaims().size());
            }
            final Graph alias=parser.parse("void f(class P*){typedef int P; P* q;}");
            final var body=body(function(alias,"f"));
            final var declaration=assertInstanceOf(Declaration.class,body.statements().getLast());
            final var localAlias=((Declaration)body.statements().getFirst()).declarators().getFirst();
            assertEquals(List.of(localAlias),targets(alias,declaration.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertEquals(ComputedType.Kind.INT,type(alias,localAlias).kind());
        }
    }

    @Test
    void unknownAndIncompatiblePrefixDoNotKeepOldSpeculativeChoice() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("#define KEY class\nvoid f(KEY Q*){Q* inner;}",
                "int Q;\n#define KEY class\nvoid f(KEY Q*){int x=0; Q*x;}",
                "class Q* h(); union Q; void f(){Q* inner;}")) {
                final Graph graph=parser.parse(source);
                final AmbiguousStatement choice=assertInstanceOf(AmbiguousStatement.class,body(function(graph,"f")).statements().getLast(),source);
                final var token=((Declaration)choice.declarationAlternative()).typeIdentifier().orElseThrow();
                assertTrue(targets(graph,token,Relation.REFERS_TO).isEmpty());
                assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());
            }
            final Graph compatible=parser.parse("class Q* h(); void f(struct Q*){Q* inner;}");
            final Declaration actual=assertInstanceOf(Declaration.class,body(function(compatible,"f")).statements().getFirst());
            assertEquals(List.of(function(compatible,"h").typeIdentifier().orElseThrow()),targets(compatible,actual.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            final Graph wrong=parser.parse("union Q* h(); void f(class Q*){Q* inner;}");
            final Declaration stillClass=assertInstanceOf(Declaration.class,body(function(wrong,"f")).statements().getFirst());
            assertEquals(List.of(function(wrong,"h").typeIdentifier().orElseThrow()),targets(wrong,stillClass.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertTrue(DiagnosticCollector.collect(wrong).stream().anyMatch(d->d.code().equals(DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY)));
        }
    }

    @Test
    void beforeForeignAndMemberContextsAreNotExpandedAndObjectOnlyBarrierSurvives() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("void earlier(){Q* inner;} void f(class Q*); void objectOnly(){struct L* a; L* b;} struct Host{void g(){Q* inner;}}; void later(){Q* inner;}");
            assertInstanceOf(AmbiguousStatement.class,body(function(graph,"earlier")).statements().getFirst());
            final var objectOnly=body(function(graph,"objectOnly"));assertInstanceOf(Declaration.class,objectOnly.statements().getLast());
            final var clazz=((TranslationUnit)graph.root()).classes().getFirst();
            final Function method=clazz.members().stream().filter(Function.class::isInstance).map(Function.class::cast).findFirst().orElseThrow();
            assertInstanceOf(AmbiguousStatement.class,body(method).statements().getFirst());
            assertInstanceOf(Declaration.class,body(function(graph,"later")).statements().getFirst());
            final Graph project=parser.parseProject(List.of(new StringSource("a.cpp","void f(class Q*);"),new StringSource("b.cpp","void g(){Q* inner;}")));
            final var second=((Project)project.root()).translationUnits().getLast();
            assertInstanceOf(AmbiguousStatement.class,body(second.functions().getFirst()).statements().getFirst());
        }
    }

    @Test
    void rawAndCfgOnlyNeverReceivePrivateSemanticFacts() throws Exception {
        final String source="void f(class Q*){Q* inner; return;}";
        try(var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final Graph graph=raw.parse(source);
            assertInstanceOf(AmbiguousStatement.class,body(function(graph,"f")).statements().getFirst());
            assertTrue(graph.identifierDeclarationClaims().isEmpty());
        }
        try(var cfg=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CFG).build())) {
            final Graph graph=cfg.parse(source);final Function f=function(graph,"f");
            final var actual=assertInstanceOf(Declaration.class,body(f).statements().getFirst());
            assertEquals(List.of(body(f).statements().getLast()),targets(graph,actual.declarators().getFirst(),Relation.CFG_NEXT));
            assertEquals(targets(graph,f,Relation.HAS_EXIT),targets(graph,body(f).statements().getLast(),Relation.CFG_NEXT));
            assertTrue(graph.nodes().stream().noneMatch(n->graph.edges(n).stream().anyMatch(e->List.of(Relation.DECLARES,Relation.HAS_SCOPE,Relation.HAS_TYPE,Relation.REFERS_TO,Relation.CALLS).contains(e.relation()))));
        }
    }

    @Test
    void noHeaderCandidateAndNoMatchingChoiceKeepExistingFastPaths() throws Exception {
        try(var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());var workers=Executors.newSingleThreadExecutor()) {
            final Graph noChoice=raw.parse("void f(class Q*){struct Q* inner;}");
            assertSame(noChoice,CppAlternativeResolver.resolve(noChoice,workers));
            final Graph independent=raw.parse("struct A; void f(){A* q;}");
            assertEquals(GraphSerializer.serialize(CppAlternativeResolver.resolve(independent)),
                GraphSerializer.serialize(CppAlternativeResolver.resolve(independent,workers)));
        }
    }

    private static String syntaxOf(final Node node) {return GraphSerializer.serialize(Graph.builder().setRoot(node).create());}
    private static Function function(final Graph graph,final String name) {return ((TranslationUnit)graph.root()).functions().stream().filter(f->f.name().equals(name)).findFirst().orElseThrow();}
    private static Block body(final Function function) {return function.bodyOptional().orElseThrow();}
    private static List<Node> targets(final Graph graph,final Node source,final Relation relation) {return graph.edges(source).stream().filter(e->e.relation()==relation).map(e->e.node()).toList();}
    private static ComputedType type(final Graph graph,final Node source) {return assertInstanceOf(ComputedType.class,targets(graph,source,Relation.HAS_TYPE).getFirst());}
}
