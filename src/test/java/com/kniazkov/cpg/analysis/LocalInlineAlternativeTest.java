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
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class LocalInlineAlternativeTest {
    private static final String GOAT="void f(){ typedef struct F {} Alias; F* p; Alias* q; } int tail;\n";

    @Test
    void exactGoatRawBranchesAndPrivateSyntaxReplacementWithoutAnyDerivedFacts() throws Exception {
        try(var rawParser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            final var raw=rawParser.parse(GOAT);
            final var rawBody=body(raw);
            final var p=assertInstanceOf(AmbiguousStatement.class,rawBody.statements().get(1));
            final var q=assertInstanceOf(AmbiguousStatement.class,rawBody.statements().get(2));
            final var pDeclaration=assertInstanceOf(Declaration.class,p.declarationAlternative());
            final var qDeclaration=assertInstanceOf(Declaration.class,q.declarationAlternative());
            assertEquals("F* p;",text(GOAT,p));assertEquals("Alias* q;",text(GOAT,q));
            assertEquals(pDeclaration.typeIdentifier().orElseThrow().fragment(),
                assertInstanceOf(Variable.class,assertInstanceOf(BinaryOperator.class,p.expression().expression().orElseThrow()).left()).fragment());
            final var chosen=CppAlternativeResolver.resolve(raw,workers);final var selected=body(chosen);
            assertSame(pDeclaration,selected.statements().get(1));assertSame(qDeclaration,selected.statements().get(2));
            assertSame(pDeclaration.typeIdentifier().orElseThrow(),((Declaration)selected.statements().get(1)).typeIdentifier().orElseThrow());
            assertSame(qDeclaration.declarators().getFirst(),((Declaration)selected.statements().get(2)).declarators().getFirst());
            assertTrue(chosen.nodes().stream().allMatch(n->chosen.edges(n).isEmpty()));
            assertTrue(chosen.nodes().stream().allMatch(n->chosen.properties(n).equals(n.properties())));
            assertTrue(chosen.identifierDeclarationClaims().isEmpty());
            assertTrue(DiagnosticCollector.collect(chosen).isEmpty());
        }
    }

    @Test
    void publicOriginalExactActualClassAliasTypesAndFlow() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final Block block=body(graph);
                final var group=assertInstanceOf(Declaration.class,block.statements().getFirst());
                final var actual=group.namedClassSpecifier().orElseThrow();final var alias=group.declarators().getFirst();
                final var p=assertInstanceOf(Declaration.class,block.statements().get(1));
                final var q=assertInstanceOf(Declaration.class,block.statements().get(2));
                final var pd=p.declarators().getFirst();final var qd=q.declarators().getFirst();
                assertEquals("F* p;",text(GOAT,p));assertEquals("Alias* q;",text(GOAT,q));
                assertEquals("F",text(GOAT,p.typeIdentifier().orElseThrow()));assertEquals("Alias",text(GOAT,q.typeIdentifier().orElseThrow()));
                assertEquals(Set.of(actual),targets(graph,p.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(Set.of(alias),targets(graph,q.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                for(final var decl:List.of(pd,qd)) {
                    assertEquals(Set.of(graph.scope(block).orElseThrow()),graph.incoming(decl,Relation.DECLARES));
                    assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(decl).orElseThrow());
                    assertEquals(ComputedType.Kind.POINTER,type(graph,decl).kind());
                }
                assertSame(type(graph,pd),type(graph,qd));assertSame(type(graph,actual),type(graph,alias));
                assertEquals(Set.of(type(graph,actual)),targets(graph,type(graph,pd),Relation.TYPE_ELEMENT));
                assertEquals(Set.of(actual),targets(graph,type(graph,actual),Relation.TYPE_DECLARATION));
                final var f=((TranslationUnit)graph.root()).functions().getFirst();
                final Node entry=targets(graph,f,Relation.HAS_ENTRY).iterator().next(),exit=targets(graph,f,Relation.HAS_EXIT).iterator().next();
                assertEquals(Set.of(pd),targets(graph,entry,Relation.CFG_NEXT));
                assertEquals(Set.of(qd),targets(graph,pd,Relation.CFG_NEXT));assertEquals(Set.of(exit),targets(graph,qd,Relation.CFG_NEXT));
                assertTrue(graph.nodes().stream().noneMatch(n->graph.edges(n).stream().anyMatch(e->e.relation().name().startsWith("DFG_"))));
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                assertTrue(graph.identifierDeclarationClaims().isEmpty());assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void selectedPublicProductsCannotLeakPrivateScopeDeclarationOrType() throws Exception {
        for(final AnalysisResult mode:List.of(AnalysisResult.CFG,AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,
            AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.DIAGNOSTICS)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                for(final Graph graph:variants(parser.parse(GOAT))) {
                    final var block=body(graph);final var group=assertInstanceOf(Declaration.class,block.statements().getFirst());
                    final var actual=group.namedClassSpecifier().orElseThrow();final var alias=group.declarators().getFirst();
                    final var p=assertInstanceOf(Declaration.class,block.statements().get(1));final var q=assertInstanceOf(Declaration.class,block.statements().get(2));
                    final boolean declarations=mode==AnalysisResult.DECLARATIONS || mode==AnalysisResult.REFERS_TO || mode==AnalysisResult.HAS_TYPE;
                    assertEquals(declarations,!graph.incoming(actual,Relation.DECLARES).isEmpty());
                    assertEquals(declarations,!graph.incoming(p.declarators().getFirst(),Relation.DECLARES).isEmpty());
                    if(mode==AnalysisResult.REFERS_TO || mode==AnalysisResult.HAS_TYPE) {
                        assertEquals(Set.of(actual),targets(graph,p.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                        assertEquals(Set.of(alias),targets(graph,q.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                    } else {
                        assertTrue(targets(graph,p.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                        assertTrue(targets(graph,q.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                    }
                    if(mode==AnalysisResult.HAS_TYPE) assertSame(type(graph,p.declarators().getFirst()),type(graph,q.declarators().getFirst()));
                    else assertTrue(graph.nodes().stream().allMatch(n->targets(graph,n,Relation.HAS_TYPE).isEmpty()));
                    if(mode==AnalysisResult.CFG || mode==AnalysisResult.DIAGNOSTICS) assertTrue(graph.nodes().stream().allMatch(n->
                        targets(graph,n,Relation.HAS_SCOPE).isEmpty() && targets(graph,n,Relation.DECLARES).isEmpty()
                            && graph.property(n,Properties.DECLARATION_KIND).isEmpty()));
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());
                }
            }
        }
    }

    @Test
    void earlierForwardAndElaboratedAnchorOnlyInSameActualBlock() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String src:List.of("void f(){struct F; typedef struct F{} Alias; F* p; Alias* q;}",
                "void f(){struct F* pre; typedef struct F{} Alias; F* p; Alias* q;}")) {
                for(final Graph graph:variants(parser.parse(src))) {
                    final var block=body(graph);
                    final var actual=assertInstanceOf(Declaration.class,block.statements().get(1)).namedClassSpecifier().orElseThrow();
                    final var alias=find(graph,"Alias");final var p=find(graph,"p");final var q=find(graph,"q");
                    assertEquals(Set.of(actual),targets(graph,base(graph,p),Relation.REFERS_TO));
                    assertEquals(Set.of(alias),targets(graph,base(graph,q),Relation.REFERS_TO));
                    final Node anchor=src.contains("F* pre")?graph.identifierDeclarationClaims().getFirst():block.statements().getFirst();
                    assertEquals(Set.of(anchor),targets(graph,type(graph,actual),Relation.TYPE_DECLARATION));
                    assertSame(type(graph,p),type(graph,q));assertSame(type(graph,actual),type(graph,alias));
                }
            }
        }
    }

    @Test
    void closestValuePathUnchangedAndSameScopeMixedRemainsUnknown() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final var graph=parser.parse("void f(){typedef struct F{} Alias; {int Alias=1,n=2; Alias*n;} Alias* q;}");
            final var inner=assertInstanceOf(Block.class,body(graph).statements().get(1));
            final var expression=assertInstanceOf(ExpressionStatement.class,inner.statements().getLast());
            final var multiplication=assertInstanceOf(BinaryOperator.class,expression.expression().orElseThrow());
            final var value=assertInstanceOf(Declaration.class,inner.statements().getFirst()).declarators().getFirst();
            assertEquals(Set.of(value),targets(graph,multiplication.left(),Relation.REFERS_TO));
            assertEquals(ComputedType.Kind.INT,type(graph,multiplication).kind());
            assertEquals(ComputedType.Kind.POINTER,type(graph,find(graph,"q")).kind());
            final var mixed=parser.parse("void f(){struct F{} object; int F=1,n=2; F*n;} int tail;");
            assertInstanceOf(AmbiguousStatement.class,body(mixed).statements().getLast());
            assertEquals(ComputedType.Kind.INT,type(mixed,find(mixed,"tail")).kind());
        }
    }

    @Test
    void beforeForeignMemberSameNameAndConflictStayRaw() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final var before=parser.parse("void f(){F* p; typedef struct F{} Alias; F* q;} int tail;");
            assertInstanceOf(AmbiguousStatement.class,body(before).statements().getFirst());
            assertEquals(ComputedType.Kind.POINTER,type(before,find(before,"q")).kind());
            final var foreign=parser.parse("void f(){{typedef struct F{} Alias;} {F* p; Alias* q;}}");
            assertEquals(2,choices(foreign).size());
            for(final String source:List.of("typedef struct F{} Alias; void f(){F* p; Alias* q;}",
                "struct H{typedef struct F{} Alias; void f(){F* p; Alias* q;}};",
                "void f(){union F; typedef struct F{} Alias; F* p; Alias* q;}",
                "void f(){struct S{typedef struct F Alias;}; F* p;}")) {
                final var graph=parser.parse(source);
                assertEquals(source.contains("Alias* q")?2:1,choices(graph).size(),source);
                for(final var choice:choices(graph)) assertTrue(targets(graph,((Declaration)choice.declarationAlternative()).typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
            }
            final var same=parser.parse("void f(){typedef struct F{} F; F* p; int tail;}");
            assertEquals(1,choices(same).size());assertTrue(graphClassClaims(same).isEmpty());
            final var parameter=parser.parse("void f(int F){struct F{} object; F* p; int tail;}");
            assertEquals(1,choices(parameter).size());
        }
    }

    @Test
    void exactRecordedMacroInvocationVetoAndUnrelatedExpansion() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("#define NAME F\nvoid f(){typedef struct NAME{} Alias; F* p; Alias* q;}",
                "#define F F\nvoid f(){typedef struct F{} Alias; F* p; Alias* q;}")) {
                for(final var graph:variants(parser.parse(source))) {
                    assertEquals(2,choices(graph).size());
                    for(final var choice:choices(graph)) {
                        final var declaration=assertInstanceOf(Declaration.class,choice.declarationAlternative());
                        assertTrue(targets(graph,declaration.declarators().getFirst(),Relation.HAS_TYPE).isEmpty());
                        assertTrue(targets(graph,declaration.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                    }
                }
            }
            final var use=parser.parse("void f(){typedef struct F{} Alias;\n#define F F\nF* p; Alias* q;}");
            assertEquals(1,choices(use).size());assertEquals(ComputedType.Kind.POINTER,type(use,find(use,"q")).kind());
            final var unrelated=parser.parse("#define N 1\nvoid f(){typedef struct F{} Alias; int n=N; F* p; Alias* q;}");
            assertTrue(choices(unrelated).isEmpty());assertSame(type(unrelated,find(unrelated,"p")),type(unrelated,find(unrelated,"q")));
        }
    }

    @Test
    void contradictoryRawLeadingTokenDoesNotCommitChoice() throws Exception {
        try(var rawParser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            final var raw=rawParser.parse(GOAT);
            final var first=assertInstanceOf(AmbiguousStatement.class,body(raw).statements().get(1));
            final var token=((Declaration)first.declarationAlternative()).typeIdentifier().orElseThrow();
            final String wire=GraphSerializer.serialize(raw);
            final int ord=token.property(Properties.TOKEN_ORDINAL).orElseThrow();
            // Exact same leading spelling/fragment but incompatible ordinal in
            // the declaration alternative; the expression witness remains original.
            final String changed=wire.replaceFirst("\\\"tokenOrdinal\\\": "+ord,"\\\"tokenOrdinal\\\": "+(ord+100));
            assertNotEquals(wire,changed);
            final var forged=GraphDeserializer.deserializeOrThrow(changed);
            final var forgedChoice=assertInstanceOf(AmbiguousStatement.class,body(forged).statements().get(1));
            assertEquals(ord+100,((Declaration)forgedChoice.declarationAlternative()).typeIdentifier().orElseThrow().property(Properties.TOKEN_ORDINAL).orElseThrow());
            assertEquals(ord,assertInstanceOf(Variable.class,assertInstanceOf(BinaryOperator.class,forgedChoice.expression().expression().orElseThrow()).left())
                .property(Properties.TOKEN_ORDINAL).orElseThrow());
            final var result=CppAlternativeResolver.resolve(forged,workers);
            assertInstanceOf(AmbiguousStatement.class,body(result).statements().get(1));
            assertTrue(result.nodes().stream().allMatch(n->result.edges(n).isEmpty()));
        }
    }

    private static List<CppClass> graphClassClaims(final Graph graph) {
        return graph.treeNodes().stream().filter(CppClass.class::isInstance).map(CppClass.class::cast)
            .filter(c->!graph.incoming(c,Relation.DECLARES).isEmpty()).toList();
    }
    private static List<AmbiguousStatement> choices(final Graph graph) {
        return graph.treeNodes().stream().filter(AmbiguousStatement.class::isInstance).map(AmbiguousStatement.class::cast).toList();
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static Block body(final Graph graph) {return ((TranslationUnit)graph.root()).functions().getFirst().bodyOptional().orElseThrow();}
    private static Declarator find(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d->d.name().equals(name)).findFirst().orElseThrow();
    }
    private static Identifier base(final Graph graph,final Declarator d) {
        return ((Declaration)graph.parent(d).orElseThrow()).typeIdentifier().orElseThrow();
    }
    private static Set<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(edge->edge.relation()==relation).map(Edge::node).collect(java.util.stream.Collectors.toSet());
    }
    private static ComputedType type(final Graph graph,final Node node) {
        final var types=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,types.size(),node.toString());
        return assertInstanceOf(ComputedType.class,types.iterator().next());
    }
    private static String text(final String source,final Node node) {
        final var f=node.fragment().orElseThrow();return source.substring(f.begin().offset(),f.end().offset());
    }
}
