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
import java.util.Map;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class MixedClassCategoryTest {
    private static final String GOAT="struct Tag {}; void before(){Tag * x;} int Tag; int x; void after(){Tag * x;}";

    @Test
    void actualWrittenAlternativesAndPrivateProofAreSeparate() throws Exception {
        try (var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var parser=new Parser(Language.CPP03);var workers=Executors.newSingleThreadExecutor()) {
            final Graph syntax=raw.parse(GOAT);
            final var before=assertInstanceOf(AmbiguousStatement.class,last(syntax,"before"));
            final var after=assertInstanceOf(AmbiguousStatement.class,last(syntax,"after"));
            final Graph selected=CppAlternativeResolver.resolve(syntax,workers);
            assertSame(before.declarationAlternative(),last(selected,"before"));
            assertSame(after.expression(),last(selected,"after"));
            assertSame(after,last(syntax,"after"));
            assertNoPrivateFacts(selected);
            final Graph full=parser.parse(GOAT);
            for(final Graph graph:List.of(full,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(full)))) {
                final var first=assertInstanceOf(Declaration.class,last(graph,"before"));
                final var next=assertInstanceOf(ExpressionStatement.class,last(graph,"after"));
                assertEquals(syntaxOf(before.declarationAlternative()),syntaxOf(first));
                assertEquals(syntaxOf(after.expression()),syntaxOf(next));
                final var unit=(TranslationUnit)graph.root();
                final var clazz=unit.classes().getFirst();
                final var tag=unit.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
                    .flatMap(group->group.declarators().stream()).filter(d->d.name().equals("Tag")).findFirst().orElseThrow();
                final var x=unit.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
                    .flatMap(group->group.declarators().stream()).filter(d->d.name().equals("x")).findFirst().orElseThrow();
                assertEquals(List.of(clazz),targets(graph,first.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                final var expression=assertInstanceOf(BinaryOperator.class,next.expression().orElseThrow());
                assertEquals(List.of(tag),targets(graph,expression.left(),Relation.REFERS_TO));
                assertEquals(List.of(x),targets(graph,expression.right(),Relation.REFERS_TO));
                assertEquals(GOAT.lastIndexOf("Tag"),expression.left().fragment().orElseThrow().begin().offset());
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertTrue(graph.edges(graph.scope(body(graph,"after")).orElseThrow()).stream().noneMatch(edge->edge.relation()==Relation.DECLARES));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void actualDirectLocalAndReverseOrdersSelectValue() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("int Tag=2; int x=3; struct Tag{}; void f(){Tag*x;}",
                "void f(){struct Tag{}; int Tag=2; int x=3; Tag*x;}",
                "void f(){int Tag=2; struct Tag{}; int x=3; Tag*x;}",
                "struct Tag{}; int Tag=2; int x=3; void f(){{Tag*x;}}")) {
                final Graph graph=parser.parse(source);Node item=last(graph,"f");
                if(item instanceof Block block)item=block.statements().getLast();
                final var expression=assertInstanceOf(ExpressionStatement.class,item,source);
                final var binary=assertInstanceOf(BinaryOperator.class,expression.expression().orElseThrow());
                assertEquals(1,targets(graph,binary.left(),Relation.REFERS_TO).size(),source);
                assertEquals(1,targets(graph,binary.right(),Relation.REFERS_TO).size(),source);
            }
        }
    }

    @Test
    void earlierIndependentlyCommittedDeclarationCanHideLaterClass() throws Exception {
        final String source="struct T{}; void f(){T * Tag; struct Tag{}; int x; Tag*x;}";
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse(source);
            final var actual=assertInstanceOf(Declaration.class,body(graph,"f").statements().getFirst()).declarators().getFirst();
            final var expression=assertInstanceOf(ExpressionStatement.class,last(graph,"f"));
            final var binary=assertInstanceOf(BinaryOperator.class,expression.expression().orElseThrow());
            assertEquals(List.of(actual),targets(graph,binary.left(),Relation.REFERS_TO));
            // Classification does not make pointer multiplication valid.
            assertTrue(targets(graph,binary,Relation.HAS_TYPE).isEmpty());
        }
    }

    @Test
    void conflictingPriorCategoriesAndUnsupportedScopesRemainUnresolved() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("struct Tag; union Tag; int Tag; int x; void f(){Tag*x;}",
                "struct Tag{}; int Tag; typedef int Tag; int x; void f(){Tag*x;}",
                "struct Tag{}; int Tag; int x; void f(){Unknown*Tag; Tag*x;}",
                "void f(){Unknown*Tag; struct Tag{}; int x; Tag*x;}",
                "struct Tag{}; int Tag; int x; void f(){for(int i=0;i<1;++i){Tag*x;}}")) {
                final Graph graph=parser.parse(source);Node item=last(graph,"f");
                if(item instanceof For loop)item=((Block)loop.body()).statements().getLast();
                assertInstanceOf(AmbiguousStatement.class,item,source);
            }
            final Graph function=parser.parse("struct Tag{}; int Tag(); int x; void f(){Tag*x;}");
            assertInstanceOf(ExpressionStatement.class,last(function,"f"));
        }
    }

    @Test
    void nearerKnownTypeValueAndSiblingCategoriesUseExistingResolution() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final String outer="struct Tag{}; int Tag; int x; ";
            assertInstanceOf(Declaration.class,last(parser.parse(outer+"void f(){struct Tag{}; Tag*x;}"),"f"));
            assertInstanceOf(Declaration.class,last(parser.parse(outer+"void f(){typedef int Tag; Tag*x;}"),"f"));
            assertInstanceOf(ExpressionStatement.class,last(parser.parse(outer+"void f(int Tag){Tag*x;}"),"f"));
            final Graph siblings=parser.parse("void f(){{struct Tag{}; int Tag; int x; Tag*x;} {struct Tag{}; Tag*x;}}");
            assertInstanceOf(ExpressionStatement.class,((Block)body(siblings,"f").statements().getFirst()).statements().getLast());
            assertInstanceOf(Declaration.class,((Block)last(siblings,"f")).statements().getLast());
        }
    }

    @Test
    void forgedWitnessLegacyOrderAndForeignScopeCannotProveCategory() throws Exception {
        try(var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var parser=new Parser(Language.CPP03);var workers=Executors.newSingleThreadExecutor()) {
            final Graph syntax=raw.parse(GOAT);
            final var choice=assertInstanceOf(AmbiguousStatement.class,last(syntax,"after"));
            final var leading=assertInstanceOf(Variable.class,((BinaryOperator)choice.expression().expression().orElseThrow()).left());
            final var forged=new Variable(leading.fragment().orElseThrow(),leading.name(),
                new NameOrder(leading.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,null));
            final Graph damaged=GraphTreeReplacer.replace(syntax,Map.of(leading,forged)).orElseThrow();
            assertNull(ElaboratedAlternativeClassifier.witness(damaged,assertInstanceOf(AmbiguousStatement.class,last(damaged,"after"))));
            assertInstanceOf(AmbiguousStatement.class,last(CppAlternativeResolver.resolve(damaged,workers),"after"));
            final var clazz=((TranslationUnit)syntax.root()).classes().getFirst();
            final var tag=((TranslationUnit)syntax.root()).declarations().stream().filter(Declaration.class::isInstance)
                .map(Declaration.class::cast).flatMap(group->group.declarators().stream()).filter(d->d.name().equals("Tag")).findFirst().orElseThrow();
            final int ordinal=tag.property(Properties.TOKEN_ORDINAL).orElseThrow();
            for(final NameOrder order:List.of(NameOrder.ABSENT,new NameOrder(ordinal,ordinal+1))) {
                final var replacement=new CppClass(clazz.fragment().orElseThrow(),clazz.name(),clazz.members(),order,clazz.key(),clazz.isDefinition());
                final Graph replaced=GraphTreeReplacer.replace(syntax,Map.of(clazz,replacement)).orElseThrow();
                assertInstanceOf(AmbiguousStatement.class,last(CppAlternativeResolver.resolve(replaced,workers),"after"));
            }
            final Graph project=parser.parseProject(List.of(new StringSource("a.cpp",GOAT),new StringSource("b.cpp","void f(){Tag*x;}")));
            final var second=((Project)project.root()).translationUnits().getLast();
            assertInstanceOf(AmbiguousStatement.class,second.functions().getFirst().bodyOptional().orElseThrow().statements().getLast());
            final Graph member=parser.parse("struct Tag{}; int Tag; int x; struct Host{void f(){Tag*x;}};");
            final var host=((TranslationUnit)member.root()).classes().getLast();
            final var method=host.members().stream().filter(Function.class::isInstance).map(Function.class::cast).findFirst().orElseThrow();
            assertInstanceOf(AmbiguousStatement.class,method.bodyOptional().orElseThrow().statements().getLast());
        }
    }

    @Test
    void cfgOnlyDoesNotReceivePrivateGraphAndNoChoiceReturnsOriginal() throws Exception {
        try(var cfg=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CFG).build());
            var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());var workers=Executors.newSingleThreadExecutor()) {
            final Graph graph=cfg.parse("struct Tag{}; int Tag; int x; void f(){Tag*x; return;}");
            final var stmt=assertInstanceOf(ExpressionStatement.class,body(graph,"f").statements().getFirst());
            assertFalse(targets(graph,stmt.expression().orElseThrow(),Relation.CFG_NEXT).isEmpty());
            assertNoPrivateFacts(graph);
            final Graph noChoice=raw.parse("struct Tag{}; int Tag; void f(){return;}");
            assertSame(noChoice,CppAlternativeResolver.resolve(noChoice,workers));
            final Graph noMixed=raw.parse("struct Tag{}; void f(){Tag*x;}");
            assertEquals(GraphSerializer.serialize(CppAlternativeResolver.resolve(noMixed)),
                GraphSerializer.serialize(CppAlternativeResolver.resolve(noMixed,workers)));
        }
    }

    private static Block body(final Graph graph,final String name) {
        return ((TranslationUnit)graph.root()).functions().stream().filter(f->f.name().equals(name)).findFirst().orElseThrow().bodyOptional().orElseThrow();
    }
    private static Statement last(final Graph graph,final String name) {return body(graph,name).statements().getLast();}
    private static String syntaxOf(final Node node) {return GraphSerializer.serialize(Graph.builder().setRoot(node).create());}
    private static List<Node> targets(final Graph graph,final Node source,final Relation relation) {
        return graph.edges(source).stream().filter(e->e.relation()==relation).map(e->e.node()).toList();
    }
    private static void assertNoPrivateFacts(final Graph graph) {
        assertTrue(graph.nodes().stream().noneMatch(node->graph.edges(node).stream().anyMatch(edge->
            List.of(Relation.DECLARES,Relation.HAS_SCOPE,Relation.HAS_TYPE,Relation.REFERS_TO,Relation.CALLS).contains(edge.relation()))));
        assertTrue(graph.identifierDeclarationClaims().isEmpty());
    }
}
