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
import org.junit.jupiter.api.Test;

class ElaboratedHeaderProducerTest {
    @Test
    void actualReturnAndNamedUnnamedSlotsPublishOneCanonicalTypePerName() throws Exception {
        final String source="class A* h(A*, class B* b, B*, struct B*); A* a; B* c; struct A{}; struct B{}; A av; B bv;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var unit=(TranslationUnit)graph.root();
                final Function h=unit.functions().getFirst();
                final Identifier a=h.typeIdentifier().orElseThrow(),b=token(h,1);
                assertEquals(java.util.Set.of(a,b),java.util.Set.copyOf(graph.identifierDeclarationClaims()));
                anchor(graph,unit,a);anchor(graph,unit,b);
                assertEquals(List.of(a),targets(graph,token(h,0),Relation.REFERS_TO));
                assertEquals(List.of(b),targets(graph,token(h,2),Relation.REFERS_TO));
                assertEquals(List.of(b),targets(graph,token(h,3),Relation.REFERS_TO));
                final var ap=type(graph,h);final var bp=type(graph,h.parameters().get(1));
                assertSame(ap,type(graph,h.parameters().getFirst()));
                assertSame(bp,type(graph,h.parameters().get(2)));
                assertSame(bp,type(graph,h.parameters().getLast()));
                assertEquals(List.of(type(graph,a)),targets(graph,ap,Relation.TYPE_ELEMENT));
                assertEquals(List.of(type(graph,b)),targets(graph,bp,Relation.TYPE_ELEMENT));
                assertSame(ap,type(graph,object(graph,"a")));assertSame(bp,type(graph,object(graph,"c")));
                assertSame(type(graph,a),type(graph,unit.classes().getFirst()));
                assertSame(type(graph,b),type(graph,unit.classes().getLast()));
                assertSame(type(graph,a),type(graph,object(graph,"av")));
                assertSame(type(graph,b),type(graph,object(graph,"bv")));
                assertTrue(graph.functionType(h).isPresent());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void earlierSlotAndTuUseDoNotSeeIntroductionAndOtherUnitsRemainIndependent() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("P* before; void h(Later*,class Later*); void f(class P*); P* after; Later* last;");
            final var unit=(TranslationUnit)graph.root();
            final var h=unit.functions().getFirst();final var f=unit.functions().getLast();
            anchor(graph,unit,token(h,1));anchor(graph,unit,token(f,0));
            assertTrue(targets(graph,token(h,0),Relation.REFERS_TO).isEmpty());
            assertTrue(targets(graph,h.parameters().getFirst(),Relation.HAS_TYPE).isEmpty());
            assertTrue(graph.functionType(h).isEmpty());
            assertTrue(targets(graph,object(graph,"before"),Relation.HAS_TYPE).isEmpty());
            assertSame(type(graph,f.parameters().getFirst()),type(graph,object(graph,"after")));
            assertSame(type(graph,h.parameters().getLast()),type(graph,object(graph,"last")));
            final Graph project=parser.parseProject(List.of(new StringSource("a.cpp","void f(class P*); P* here;"),
                new StringSource("b.cpp","P* before; void g(class P*); P* after;")));
            final var units=((Project)project.root()).translationUnits();
            final Identifier first=token(units.getFirst().functions().getFirst(),0),second=token(units.getLast().functions().getFirst(),0);
            anchor(project,units.getFirst(),first);anchor(project,units.getLast(),second);
            assertNotSame(type(project,first),type(project,second));
            assertTrue(targets(project,object(project,"before"),Relation.HAS_TYPE).isEmpty());
        }
    }

    @Test
    void actualHeaderEndByValueDefinitionFailsWhilePrototypesAndPointersRemainValid() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("void f(class P p){}","void f(class P){}","class P f(){return 0;}",
                "void f(class P p);","class P f();","void f(class P*p){}","class P* f(){return 0;}")) {
                final Graph graph=parser.parse(source);final var unit=(TranslationUnit)graph.root();
                final Function f=unit.functions().getFirst();final boolean result=f.typeIdentifier().isPresent();
                final Identifier actual=result?f.typeIdentifier().orElseThrow():token(f,0);
                final boolean incomplete=source.contains("{")&&!source.contains("*");
                anchor(graph,unit,actual);
                assertEquals(!incomplete,graph.functionType(f).isPresent(),source);
                final var errors=DiagnosticCollector.collect(graph);assertEquals(incomplete?1:0,errors.size(),source);
                if(incomplete) {
                    assertEquals(result?DiagnosticCodes.INVALID_FUNCTION_RESULT:DiagnosticCodes.INVALID_FUNCTION_PARAMETER,errors.getFirst().code());
                    assertEquals(actual.fragment(),errors.getFirst().fragment());
                    assertTrue(targets(graph,f,Relation.HAS_ENTITY).isEmpty());
                }
            }
        }
    }

    @Test
    void repeatedClassKeyAndLaterExplicitWrongKeyUseExistingExactDiagnostics() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("class P* h(struct P*, union P*); union P; P* later;");
            final var unit=(TranslationUnit)graph.root();final var h=unit.functions().getFirst();final Identifier first=h.typeIdentifier().orElseThrow();
            assertEquals(List.of(first),graph.identifierDeclarationClaims());anchor(graph,unit,first);
            assertEquals(List.of(first),targets(graph,token(h,0),Relation.REFERS_TO));
            assertTrue(targets(graph,token(h,1),Relation.REFERS_TO).isEmpty());
            assertTrue(graph.functionType(h).isEmpty());
            final var errors=DiagnosticCollector.collect(graph);
            assertTrue(errors.stream().anyMatch(d->d.code().equals(DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY)
                && d.fragment().equals(token(h,1).fragment())));
            assertTrue(errors.stream().anyMatch(d->d.code().equals(DiagnosticCodes.CONFLICTING_CLASS_KEY)));
        }
    }

    @Test
    void macroHiddenAndUnsupportedHeaderCannotIntroduceOrAuthorizeLaterObject() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("#define KEY class\nvoid f(KEY P*); struct P* later;",
                "#define NAME P\nvoid f(class NAME*); struct P* later;")) {
                final Graph graph=parser.parse(source);
                assertTrue(graph.identifierDeclarationClaims().isEmpty(),source);
                assertTrue(targets(graph,object(graph,"later"),Relation.HAS_TYPE).isEmpty(),source);
            }
            final Graph graph=parser.parse("void f(class P*,void (*p)(class N*));");
            assertTrue(graph.identifierDeclarationClaims().isEmpty());
        }
    }

    @Test
    void privateAliasClassifierUnchangedButConflictingAliasDoesNotBecomeCallable() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String alias:List.of("T","F")) {
                final Graph graph=parser.parse("void f(class T*); typedef int "+alias+"(); "+alias+" g; int run(){g();return 0;}");
                final var unit=(TranslationUnit)graph.root();final var f=unit.functions().getFirst();
                anchor(graph,unit,token(f,0));
                final Function g=unit.functions().stream().filter(fn->fn.name().equals("g")).findFirst().orElseThrow();
                assertTrue(g.aliasDeclarator().isPresent(),"the existing private classifier was not changed");
                final NamedCall call=graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).findFirst().orElseThrow();
                assertEquals(List.of(g),targets(graph,call,Relation.CALL_CANDIDATE));
                final boolean valid=alias.equals("F");
                assertEquals(valid,graph.functionType(g).isPresent());
                assertEquals(valid?List.of(g):List.of(),targets(graph,call,Relation.CALLS));
                assertEquals(valid,!targets(graph,g,Relation.HAS_ENTITY).isEmpty());
            }
        }
    }

    @Test
    void priorParameterValueIsSkippedOnlyForMarkedBaseAndTuTypeDoesNotLeakIntoOrdinaryShadow() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("void f(int T,struct T*p,T* ordinary); T* after;");
            final var unit=(TranslationUnit)graph.root();final var f=unit.functions().getFirst();
            final Identifier first=token(f,1);
            anchor(graph,unit,first);
            assertTrue(targets(graph,token(f,2),Relation.REFERS_TO).isEmpty());
            assertTrue(targets(graph,f.parameters().getLast(),Relation.HAS_TYPE).isEmpty());
            assertSame(type(graph,f.parameters().get(1)),type(graph,object(graph,"after")));
            assertTrue(graph.functionType(f).isEmpty());
        }
    }

    private static List<Graph> variants(final Graph graph) throws Exception {return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));}
    private static Identifier token(final Function f,final int slot) {return f.parameters().get(slot).typeIdentifier().orElseThrow();}
    private static void anchor(final Graph graph,final TranslationUnit unit,final Identifier token) {
        assertEquals(java.util.Set.of(graph.scope(unit).orElseThrow()),graph.incoming(token,Relation.DECLARES));
        assertEquals(DeclarationKind.TYPE_DECLARATION,graph.declarationKind(token).orElseThrow());
        assertEquals(token.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,graph.property(token,Properties.DECLARATION_ORDER).orElseThrow());
        assertTrue(ClassNameIndex.verifiedIntroducedOccurrence(graph,token));
        assertTrue(targets(graph,token,Relation.REFERS_TO).isEmpty());
        assertEquals(List.of(token),targets(graph,type(graph,token),Relation.TYPE_DECLARATION));
    }
    private static Declarator object(final Graph graph,final String name) {return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast).filter(d->d.name().equals(name)).findFirst().orElseThrow();}
    private static List<Node> targets(final Graph graph,final Node source,final Relation relation) {return graph.edges(source).stream().filter(e->e.relation()==relation).map(e->e.node()).toList();}
    private static ComputedType type(final Graph graph,final Node source) {return assertInstanceOf(ComputedType.class,targets(graph,source,Relation.HAS_TYPE).getFirst());}
}
