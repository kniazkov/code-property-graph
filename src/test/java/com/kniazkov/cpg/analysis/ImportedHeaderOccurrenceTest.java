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
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ImportedHeaderOccurrenceTest {
    @Test
    void actualReturnAndUnnamedParameterAreIndependentCanonicalTuAnchors() throws Exception {
        final Graph raw = indexed("class A* h(A*, class B*, B*); A* a; B* b; struct A{}; struct B{}; A av; B bv;");
        final Function h = unit(raw).functions().getFirst();
        final Graph imported = register(register(raw, h.typeIdentifier().orElseThrow()), token(h, 1));
        for (final Graph graph : variants(imported)) {
            final Function f = unit(graph).functions().getFirst();
            final Identifier a = f.typeIdentifier().orElseThrow(), b = token(f, 1);
            assertSame(a, ClassNameIndex.anchor(graph, a));
            assertSame(b, ClassNameIndex.anchor(graph, b));
            final Graph result = analyze(graph);
            assertTrue(targets(result,a,Relation.REFERS_TO).isEmpty());
            assertTrue(targets(result,b,Relation.REFERS_TO).isEmpty());
            assertEquals(List.of(a),targets(result,token(f,0),Relation.REFERS_TO));
            assertEquals(List.of(b),targets(result,token(f,2),Relation.REFERS_TO));
            assertSame(type(result,f),type(result,f.parameters().getFirst()));
            assertSame(type(result,f.parameters().get(1)),type(result,f.parameters().getLast()));
            assertEquals(List.of(a),targets(result,type(result,a),Relation.TYPE_DECLARATION));
            assertEquals(List.of(b),targets(result,type(result,b),Relation.TYPE_DECLARATION));
            assertSame(type(result,a),type(result,unit(graph).classes().getFirst()));
            assertSame(type(result,b),type(result,unit(graph).classes().getLast()));
            assertSame(type(result,f),type(result,object(graph,"a")));
            assertSame(type(result,a),type(result,object(graph,"av")));
            assertSame(type(result,b),type(result,object(graph,"bv")));
            assertTrue(result.functionType(f).isPresent());
            assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.completeness(result,type(result,a),object(graph,"av")));
        }
    }

    @Test
    void predecessorAndSameHeaderOrderAreNotReadFromOwnClaim() throws Exception {
        final Graph raw=indexed("void f(class P*, class P*); struct P* later;");
        final Function f=unit(raw).functions().getFirst();
        for(final Graph graph:variants(register(raw,token(f,0)))) {
            final Function actual=unit(graph).functions().getFirst();
            final Graph result=analyze(graph);
            assertSame(token(actual,0),ClassNameIndex.anchor(graph,token(actual,0)));
            assertEquals(List.of(token(actual,0)),targets(result,token(actual,1),Relation.REFERS_TO));
            assertSame(type(result,actual.parameters().getFirst()),type(result,actual.parameters().getLast()));
        }
        for(final Graph graph:variants(register(raw,token(f,1)))) {
            final Function actual=unit(graph).functions().getFirst();
            assertNull(ClassNameIndex.anchor(graph,token(actual,1)));
            assertTrue(targets(analyze(graph),object(graph,"later"),Relation.HAS_TYPE).isEmpty());
        }
        for(final Graph graph:variants(register(register(raw,token(f,0)),token(f,1)))) {
            final Function actual=unit(graph).functions().getFirst();
            assertSame(token(actual,0),ClassNameIndex.anchor(graph,token(actual,0)));
            assertNull(ClassNameIndex.anchor(graph,token(actual,1)));
        }
        final Graph earlier=indexed("void h(Later*, class Later*); Later* after;");
        for(final Graph graph:variants(register(earlier,token(unit(earlier).functions().getFirst(),1)))) {
            final Function actual=unit(graph).functions().getFirst();
            final Graph result=analyze(graph);
            assertTrue(targets(result,token(actual,0),Relation.REFERS_TO).isEmpty());
            assertTrue(targets(result,actual.parameters().getFirst(),Relation.HAS_TYPE).isEmpty());
            assertEquals(List.of(token(actual,1)),targets(result,base(graph,"after"),Relation.REFERS_TO));
        }
    }

    @Test
    void priorObjectsAndHeadersUseOneIndependentReplay() throws Exception {
        for(final String source:List.of("struct P* first; void f(class P*);", "void f(class P*); struct P* first;")) {
            final Graph raw=indexed(source);
            final Identifier header=token(unit(raw).functions().getFirst(),0), object=base(raw,"first");
            final boolean objectFirst=source.startsWith("struct");
            for(final Graph graph:variants(register(raw,objectFirst?header:object))) {
                final Identifier rejected=objectFirst?token(unit(graph).functions().getFirst(),0):base(graph,"first");
                assertNull(ClassNameIndex.anchor(graph,rejected));
            }
            for(final Graph graph:variants(register(raw,objectFirst?object:header))) {
                final Identifier first=objectFirst?base(graph,"first"):token(unit(graph).functions().getFirst(),0);
                final Identifier later=objectFirst?token(unit(graph).functions().getFirst(),0):base(graph,"first");
                assertSame(first,ClassNameIndex.anchor(graph,first));
                assertEquals(List.of(first),targets(analyze(graph),later,Relation.REFERS_TO));
            }
        }
    }

    @Test
    void invalidHeaderRoleOwnerBoundaryAndKnownTypesAreNotIntroductions() throws Exception {
        final Graph raw=indexed("void f(class P*); struct P* later;");
        final Function f=unit(raw).functions().getFirst();
        final Identifier token=token(f,0);
        final Scope owner=raw.scope(unit(raw)).orElseThrow(), wrong=raw.scope(f).orElseThrow();
        final int order=token.property(Properties.TOKEN_ORDINAL).orElseThrow()+1;
        for(final Graph invalid:List.of(
            raw.edit().addProperty(token,Properties.DECLARATION_KIND,DeclarationKind.TYPE_DECLARATION.name()).addProperty(token,Properties.DECLARATION_ORDER,order).create(),
            claim(raw,token,wrong,order,DeclarationKind.TYPE_DECLARATION),
            claim(raw,token,owner,order+1,DeclarationKind.TYPE_DECLARATION),
            claim(raw,token,owner,order,DeclarationKind.DEFINITION),
            register(raw,token).edit().addEdge(wrong,token,Relation.DECLARES).create(),
            register(raw,token).edit().addEdge(token,token,Relation.REFERS_TO).create())) {
            for(final Graph graph:variants(invalid)) {
                assertNull(ClassNameIndex.anchor(graph,token(unit(graph).functions().getFirst(),0)));
                assertTrue(targets(analyze(graph),object(graph,"later"),Relation.HAS_TYPE).isEmpty());
            }
        }
        for(final String source:List.of("class P; void f(class P*);","typedef int P; void f(class P*);","union P; void f(class P*);","void f(P*);")) {
            final Graph graph=indexed(source);
            final Identifier name=token(unit(graph).functions().getFirst(),0);
            assertNull(ClassNameIndex.anchor(register(graph,name),name));
        }
    }

    @Test
    void actualSameHeaderDefinitionCompletenessAtEndNotNameOrdinal() throws Exception {
        for(final String source:List.of("void f(class P p){}","void f(class P){}","class P f(){return 0;}","void f(class P p);","class P f();","void f(class P*p){}","class P* f(){return 0;}")) {
            final Graph raw=indexed(source);
            final Function function=unit(raw).functions().getFirst();
            final boolean result=function.typeIdentifier().isPresent();
            final boolean incomplete=source.contains("{")&&!source.contains("*");
            final Identifier anchor=result?function.typeIdentifier().orElseThrow():token(function,0);
            for(final Graph graph:variants(register(raw,anchor))) {
                final Function f=unit(graph).functions().getFirst();
                final Identifier actual=result?f.typeIdentifier().orElseThrow():token(f,0);
                final Graph typed=analyze(graph);
                assertSame(actual,ClassNameIndex.anchor(graph,actual),source);
                assertEquals(!incomplete,typed.functionType(f).isPresent(),source);
                final var errors=DiagnosticCollector.collect(typed);
                assertEquals(incomplete?1:0,errors.size(),source);
                if(incomplete) {
                    assertEquals(result?DiagnosticCodes.INVALID_FUNCTION_RESULT:DiagnosticCodes.INVALID_FUNCTION_PARAMETER,errors.getFirst().code());
                    assertEquals(actual.fragment().orElseThrow().begin(),errors.getFirst().fragment().orElseThrow().begin());
                }
            }
        }
    }

    @Test
    void actualBodyAndLaterUnitUsesOnlyFollowVerifiedHeader() throws Exception {
        final Graph raw=indexed("void f(class Q*){struct Q* q; Q* unresolved;} struct Q* after;");
        for(final Graph graph:variants(register(raw,token(unit(raw).functions().getFirst(),0)))) {
            final Identifier anchor=token(unit(graph).functions().getFirst(),0);
            final Graph result=analyze(graph);
            assertEquals(List.of(anchor),targets(result,base(graph,"q"),Relation.REFERS_TO));
            assertEquals(List.of(anchor),targets(result,base(graph,"after"),Relation.REFERS_TO));
            assertSame(type(result,object(graph,"q")),type(result,object(graph,"after")));
            assertEquals(1,result.identifierDeclarationClaims().size());
        }
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("void f(class Q*){struct Q* q; Q* unresolved;} struct Q* after;");
            assertTrue(graph.identifierDeclarationClaims().isEmpty());
            assertTrue(targets(graph,base(graph,"q"),Relation.REFERS_TO).isEmpty());
            assertTrue(targets(graph,base(graph,"after"),Relation.REFERS_TO).isEmpty());
        }
    }

    @Test
    void contradictoryOrdinalAndEarlierMissingObjectDoNotCertifyAnyHeaderIdentity() throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            final Graph raw=parser.parse("void f(class P*, class P*);");
            final Function f=unit(raw).functions().getFirst();
            final Identifier second=token(f,1);
            final Identifier forged=new Identifier(second.fragment().orElseThrow(),"P",
                new NameOrder(token(f,0).property(Properties.TOKEN_ORDINAL).orElseThrow(),null));
            final Graph damaged=GraphTreeReplacer.replace(raw,Map.of(second,forged)).orElseThrow();
            final Graph indexed=GraphPassGroup.run(GraphPassGroup.run(damaged,List.of(new ScopePass()),workers),List.of(new DeclarationPass(false)),workers);
            final Function actual=unit(indexed).functions().getFirst();
            final Graph both=register(register(indexed,token(actual,0)),token(actual,1));
            for(final Graph graph:variants(both)) {
                assertNull(ClassNameIndex.anchor(graph,token(unit(graph).functions().getFirst(),0)));
                assertNull(ClassNameIndex.anchor(graph,token(unit(graph).functions().getFirst(),1)));
            }
        }
        final Graph raw=indexed("class P; void f(class P*); void g(class P*);");
        final Function last=unit(raw).functions().getLast();
        final Graph malformed=register(raw,token(last,0));
        for(final Graph graph:variants(malformed)) {
            final Graph result=analyze(graph);
            assertEquals(List.of(unit(graph).classes().getFirst()),targets(result,token(unit(graph).functions().getFirst(),0),Relation.REFERS_TO));
            assertNull(ClassNameIndex.anchor(graph,token(unit(graph).functions().getLast(),0)));
        }
    }

    private static Graph indexed(final String source) throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());var workers=Executors.newSingleThreadExecutor()) {
            return GraphPassGroup.run(GraphPassGroup.run(parser.parse(source),List.of(new ScopePass()),workers),List.of(new DeclarationPass(false)),workers);
        }
    }
    private static Graph analyze(final Graph graph) throws Exception {
        try(var workers=Executors.newSingleThreadExecutor()) {
            return GraphPassGroup.run(graph,List.of(new NameLookupPass(),new DeclarationTypePass()),workers);
        }
    }
    private static Graph register(final Graph graph,final Identifier token) {
        return claim(graph,token,graph.scope(unit(graph)).orElseThrow(),token.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,DeclarationKind.TYPE_DECLARATION);
    }
    private static Graph claim(final Graph graph,final Identifier token,final Scope owner,final int order,final DeclarationKind role) {
        return graph.edit().addEdge(owner,token,Relation.DECLARES).addProperty(token,Properties.DECLARATION_KIND,role.name())
            .addProperty(token,Properties.DECLARATION_ORDER,order).create();
    }
    private static List<Graph> variants(final Graph graph) throws Exception {return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));}
    private static TranslationUnit unit(final Graph graph) {return (TranslationUnit)graph.root();}
    private static Identifier token(final Function f,final int slot) {return f.parameters().get(slot).typeIdentifier().orElseThrow();}
    private static Declarator object(final Graph graph,final String name) {return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast).filter(d->d.name().equals(name)).findFirst().orElseThrow();}
    private static Identifier base(final Graph graph,final String name) {return ((Declaration)graph.parent(object(graph,name)).orElseThrow()).typeIdentifier().orElseThrow();}
    private static List<Node> targets(final Graph graph,final Node source,final Relation relation) {return graph.edges(source).stream().filter(e->e.relation()==relation).map(e->e.node()).toList();}
    private static ComputedType type(final Graph graph,final Node source) {return assertInstanceOf(ComputedType.class,targets(graph,source,Relation.HAS_TYPE).getFirst());}
}
