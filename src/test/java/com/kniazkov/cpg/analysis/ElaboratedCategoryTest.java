/*
 * Copyright 2026 Ivan Kniazkov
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
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ElaboratedCategoryTest {
    private static final String GOAT="int Local; void f(){ struct Local *q; Local *r; }";

    @Test
    void actualGoatRawAmbiguityCommitsOnlyProvedIntroducedType() throws Exception {
        try(var rawParser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var parser=new Parser(Language.CPP03)) {
            final Graph raw=rawParser.parse(GOAT);
            final AmbiguousStatement choice=assertInstanceOf(AmbiguousStatement.class,body(raw).statements().getLast());
            final Identifier token=ElaboratedAlternativeClassifier.witness(raw,choice);
            assertNotNull(token);
            assertEquals("Local",GOAT.substring(token.fragment().orElseThrow().begin().offset(),token.fragment().orElseThrow().end().offset()));
            assertTrue(raw.identifierDeclarationClaims().isEmpty());
            try (var workers=Executors.newSingleThreadExecutor()) {
                final Graph exactChoice=CppAlternativeResolver.resolve(raw,workers);
                assertSame(choice.declarationAlternative(),body(exactChoice).statements().getLast());
                assertTrue(exactChoice.identifierDeclarationClaims().isEmpty());
            }
            final var parsed=parser.parse(GOAT);
            for(final Graph graph:List.of(parsed,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(parsed)))) {
                final Declaration actual=assertInstanceOf(Declaration.class,body(graph).statements().getLast());
                final var expected=choice.declarationAlternative().fragment().orElseThrow();
                final var written=actual.fragment().orElseThrow();
                assertEquals(expected.source().name(),written.source().name());
                assertEquals(expected.begin(),written.begin());
                assertEquals(expected.end(),written.end());
                assertEquals(token.property(Properties.TOKEN_ORDINAL),actual.typeIdentifier().orElseThrow().property(Properties.TOKEN_ORDINAL));
                final var anchor=base(graph,"q");
                assertEquals(List.of(anchor),graph.identifierDeclarationClaims());
                assertEquals(List.of(anchor),targets(graph,base(graph,"r"),Relation.REFERS_TO));
                assertSame(type(graph,object(graph,"q")),type(graph,object(graph,"r")));
                assertEquals(List.of(anchor),targets(graph,type(graph,anchor),Relation.TYPE_DECLARATION));
                assertEquals(List.of(type(graph,anchor)),targets(graph,type(graph,object(graph,"r")),Relation.TYPE_ELEMENT));
                assertEquals(List.of(object(graph,"r")),targets(graph,object(graph,"q"),Relation.CFG_NEXT));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void beforeAndForeignScopesCannotSeeLaterIntroduction() throws Exception {
        final String source="void f(){Local* before; struct Local*q; Local* after;} void g(){Local* foreign;}";
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse(source);
            final var f=body(graph);
            assertInstanceOf(AmbiguousStatement.class,f.statements().getFirst());
            assertInstanceOf(Declaration.class,f.statements().getLast());
            assertInstanceOf(AmbiguousStatement.class,((TranslationUnit)graph.root()).functions().getLast()
                .bodyOptional().orElseThrow().statements().getFirst());
            assertEquals(List.of(base(graph,"q")),targets(graph,base(graph,"after"),Relation.REFERS_TO));
            for(final String name:List.of("before","foreign")) {
                assertTrue(targets(graph,object(graph,name),Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    @Test
    void nearestActualValueCategoryStillHidesClassWithoutInventedBinding() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("void f(){int V; int r; struct V* p; V*r;}");
            assertInstanceOf(ExpressionStatement.class,body(graph).statements().getLast());
            assertEquals(List.of(base(graph,"p")),graph.identifierDeclarationClaims());
            final Variable sameScope=graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                .filter(v->v.name().equals("V")).findFirst().orElseThrow();
            final Declarator actual=object(graph,"V");
            assertEquals(List.of(actual),targets(graph,sameScope,Relation.REFERS_TO));
            assertSame(type(graph,actual),type(graph,sameScope));
            assertEquals(graph.incoming(base(graph,"p"),Relation.DECLARES),graph.incoming(actual,Relation.DECLARES));
            assertNotSame(type(graph,base(graph,"p")),type(graph,actual));
            final Graph nested=parser.parse("void f(){struct V* p; {int V; int r; V*r;}}");
            assertInstanceOf(ExpressionStatement.class,((Block)body(nested).statements().getLast()).statements().getLast());
            final Variable value=nested.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                .filter(v->v.name().equals("V")).findFirst().orElseThrow();
            assertEquals(List.of(object(nested,"V")),targets(nested,value,Relation.REFERS_TO));
        }
    }

    @Test
    void existingClassAliasAndOwnInjectedCategoryAreNotRegressed() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph explicit=parser.parse("class C; void f(){struct C*p; C*r;}");
            assertInstanceOf(Declaration.class,body(explicit).statements().getLast());
            assertTrue(explicit.identifierDeclarationClaims().isEmpty());
            assertSame(type(explicit,object(explicit,"p")),type(explicit,object(explicit,"r")));
            final Graph alias=parser.parse("typedef int T; void f(){struct T*p; T*r;}");
            assertInstanceOf(Declaration.class,body(alias).statements().getLast());
            assertTrue(alias.identifierDeclarationClaims().isEmpty());
            assertTrue(targets(alias,object(alias,"p"),Relation.HAS_TYPE).isEmpty());
            assertEquals(ComputedType.Kind.POINTER,type(alias,object(alias,"r")).kind());
            final Graph own=parser.parse("struct S{void f(){struct S*p; S*q;}};");
            assertTrue(own.identifierDeclarationClaims().isEmpty());
            assertSame(type(own,object(own,"p")),type(own,object(own,"q")));
        }
    }

    @Test
    void actualUnknownShadowAndForgedAlternativeWitnessRemainAmbiguous() throws Exception {
        try(var parser=new Parser(Language.CPP03);
            var rawParser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            final Graph unknown=parser.parse("int T; void f(){Unknown*T; struct T*p; T*r;}");
            assertInstanceOf(AmbiguousStatement.class,body(unknown).statements().getLast());
            assertTrue(unknown.identifierDeclarationClaims().isEmpty());
            final Graph raw=rawParser.parse(GOAT);
            final var choice=assertInstanceOf(AmbiguousStatement.class,body(raw).statements().getLast());
            final Variable leading=raw.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                .filter(node->node.name().equals("Local")).findFirst().orElseThrow();
            final var forged=new Variable(leading.fragment().orElseThrow(),leading.name(),
                new NameOrder(leading.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,null));
            final Graph damaged=GraphTreeReplacer.replace(raw,Map.of(leading,forged)).orElseThrow();
            assertNull(ElaboratedAlternativeClassifier.witness(damaged,
                assertInstanceOf(AmbiguousStatement.class,body(damaged).statements().getLast())));
            final Graph resolved=CppAlternativeResolver.resolve(damaged,workers);
            assertInstanceOf(AmbiguousStatement.class,body(resolved).statements().getLast());
            assertTrue(resolved.identifierDeclarationClaims().isEmpty());
            assertTrue(resolved.nodes().stream().noneMatch(node->resolved.edges(node).stream().anyMatch(e->
                e.relation()==Relation.DECLARES || e.relation()==Relation.HAS_SCOPE || e.relation()==Relation.HAS_TYPE)));
        }
    }

    @Test
    void selectedProductsNeverLeakPrivateScopesOrRegistrations() throws Exception {
        for(final AnalysisResult mode:List.of(AnalysisResult.CFG,AnalysisResult.SCOPES,AnalysisResult.DIAGNOSTICS,
                AnalysisResult.CONSTANTS,AnalysisResult.DECLARATIONS,AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,
                AnalysisResult.CALL_LOOKUP,AnalysisResult.CALLS,AnalysisResult.DFG,AnalysisResult.DEFAULT_ARGUMENTS)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                final Graph graph=parser.parse(GOAT);
                assertInstanceOf(Declaration.class,body(graph).statements().getLast(),mode.name());
                final boolean unindexed=mode==AnalysisResult.CFG || mode==AnalysisResult.SCOPES
                    || mode==AnalysisResult.DIAGNOSTICS || mode==AnalysisResult.CONSTANTS;
                assertEquals(unindexed?0:1,graph.identifierDeclarationClaims().size(),mode.name());
                if(unindexed) {
                    assertTrue(graph.nodes().stream().noneMatch(node->graph.edges(node).stream().anyMatch(edge->
                        edge.relation()==Relation.DECLARES || edge.relation()==Relation.HAS_TYPE || edge.relation()==Relation.REFERS_TO)));
                    if(mode!=AnalysisResult.SCOPES) assertTrue(graph.nodes().stream().noneMatch(node->graph.edges(node).stream()
                        .anyMatch(edge->edge.relation()==Relation.HAS_SCOPE)));
                }
                if(mode==AnalysisResult.CFG) assertEquals(List.of(object(graph,"r")),targets(graph,object(graph,"q"),Relation.CFG_NEXT));
                if(mode==AnalysisResult.DECLARATIONS) assertTrue(targets(graph,base(graph,"r"),Relation.REFERS_TO).isEmpty());
                if(mode==AnalysisResult.REFERS_TO) {
                    assertEquals(List.of(base(graph,"q")),targets(graph,base(graph,"r"),Relation.REFERS_TO));
                    assertTrue(targets(graph,base(graph,"q"),Relation.HAS_TYPE).isEmpty());
                }
            }
        }
    }

    @Test
    void projectUnitsAndNestedScopesUseOnlyTheirActualIntroducedIdentity() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parseProject(List.of(
                new StringSource("a.cpp","void f(){struct Local*q; {Local*r;} }"),
                new StringSource("b.cpp","void g(){Local* foreign;}"),
                new StringSource("c.cpp","void h(){struct Local*s; Local*t;}")));
            assertEquals(Set.of(base(graph,"q"),base(graph,"s")),Set.copyOf(graph.identifierDeclarationClaims()));
            assertEquals(List.of(base(graph,"q")),targets(graph,base(graph,"r"),Relation.REFERS_TO));
            assertEquals(List.of(base(graph,"s")),targets(graph,base(graph,"t"),Relation.REFERS_TO));
            assertTrue(targets(graph,object(graph,"foreign"),Relation.HAS_TYPE).isEmpty());
            assertNotSame(type(graph,base(graph,"q")),type(graph,base(graph,"s")));
        }
    }

    @Test
    void noCandidateAndNoAffectedChoiceKeepOldSyntaxFastPath() throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            for(final String source:List.of("int x;", "struct X*p; struct X{};")) {
                final Graph raw=parser.parse(source);
                assertSame(raw,CppAlternativeResolver.resolve(raw,workers));
            }
            final Graph independent=parser.parse("int n; void f(){int r; n*r; struct X*p;}");
            final Graph legacy=CppAlternativeResolver.resolve(independent);
            final Graph current=CppAlternativeResolver.resolve(independent,workers);
            assertEquals(GraphSerializer.serialize(legacy),GraphSerializer.serialize(current));
            assertTrue(current.identifierDeclarationClaims().isEmpty());
            assertTrue(current.nodes().stream().noneMatch(node->current.edges(node).stream().anyMatch(edge->
                edge.relation()==Relation.HAS_SCOPE || edge.relation()==Relation.DECLARES)));
        }
    }

    @Test
    void existingPrivateFunctionalAliasClassifierAndB4DoNotLeakPrerequisites() throws Exception {
        final String source="typedef int F(int); F known; int Local; void f(){struct Local*q; Local*r;}";
        try(var cfgParser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CFG).build());
            var parser=new Parser(Language.CPP03)) {
            final Graph cfg=cfgParser.parse(source);
            final Graph graph=parser.parse(source);
            for(final Graph variant:List.of(cfg,graph)) {
                assertTrue(variant.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                    .anyMatch(function->function.name().equals("known")));
                assertEquals("Local",base(variant,"r").name());
            }
            assertTrue(cfg.identifierDeclarationClaims().isEmpty());
            assertTrue(cfg.nodes().stream().noneMatch(node->cfg.edges(node).stream().anyMatch(edge->
                edge.relation()==Relation.HAS_SCOPE || edge.relation()==Relation.DECLARES
                    || edge.relation()==Relation.REFERS_TO || edge.relation()==Relation.HAS_TYPE)));
            assertEquals(List.of(base(graph,"q")),graph.identifierDeclarationClaims());
            assertEquals(List.of(base(graph,"q")),targets(graph,base(graph,"r"),Relation.REFERS_TO));
            assertSame(type(graph,object(graph,"q")),type(graph,object(graph,"r")));
        }
    }

    private static Block body(final Graph graph) {
        return ((TranslationUnit)graph.root()).functions().getFirst().bodyOptional().orElseThrow();
    }

    private static Declarator object(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(decl->decl.name().equals(name)).findFirst().orElseThrow();
    }

    private static Identifier base(final Graph graph,final String name) {
        return ((Declaration)graph.parent(object(graph,name)).orElseThrow()).typeIdentifier().orElseThrow();
    }

    private static List<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(edge->edge.relation()==relation).map(edge->edge.node()).toList();
    }

    private static ComputedType type(final Graph graph,final Node node) {
        final var types=targets(graph,node,Relation.HAS_TYPE);
        assertEquals(1,types.size(),node.toString());
        return assertInstanceOf(ComputedType.class,types.getFirst());
    }
}
