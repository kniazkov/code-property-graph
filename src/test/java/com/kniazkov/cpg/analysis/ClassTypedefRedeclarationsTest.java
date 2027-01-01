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
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ClassTypedefRedeclarationsTest {
    private static final String GOAT="struct S { typedef int I; typedef int I; I a; }; typedef int T; typedef int T; T b;\n";

    @Test
    void exactGoatReportsLaterAliasNotTypeConflictOrBinding() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final var aliases=objects(graph,"I");
                final var first=aliases.getFirst();final var later=aliases.getLast();
                assertEquals(2,aliases.size());
                assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(later).orElseThrow());
                final var clazz=((TranslationUnit)graph.root()).classes().getFirst();
                assertEquals(Set.of(graph.scope(clazz).orElseThrow()),graph.incoming(first,Relation.DECLARES));
                assertEquals(graph.incoming(first,Relation.DECLARES),graph.incoming(later,Relation.DECLARES));
                assertSame(type(graph,first),type(graph,later));
                assertEquals(5,first.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(9,later.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(6,first.property(Properties.DECLARATION_ORDER).orElseThrow());
                assertEquals(10,later.property(Properties.DECLARATION_ORDER).orElseThrow());
                exactDiagnostic(graph,GOAT,later,GOAT.indexOf("I",GOAT.indexOf("I")+1));
                final var a=objects(graph,"a").getFirst();
                assertTrue(targets(graph,a,Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,base(graph,a),Relation.REFERS_TO).isEmpty());
                final var ts=objects(graph,"T");final var b=objects(graph,"b").getFirst();
                assertEquals(2,ts.size());
                assertSame(type(graph,ts.getFirst()),type(graph,ts.getLast()));
                assertSame(type(graph,ts.getFirst()),type(graph,b));
                assertEquals(List.of(ts.getFirst()),targets(graph,base(graph,b),Relation.REFERS_TO));
            }
        }
    }

    @Test
    void differentAndPointerAliasTypesHaveSameScopeDiagnosticAtExactName() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("struct S{typedef int I; typedef double I; I a;}; int tail;",
                "struct S{typedef int *I; typedef int *I; I a;}; int tail;",
                "struct S{typedef int I,I; I a;}; int tail;",
                "void f(){struct S{typedef int I;typedef int I;I a;}; int tail;}")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var aliases=objects(graph,"I");
                    final var first=aliases.getFirst();final var later=aliases.getLast();
                    final int offset=source.indexOf("I",source.indexOf("I")+1);
                    exactDiagnostic(graph,source,later,offset);
                    assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(later).orElseThrow());
                    assertEquals(graph.incoming(first,Relation.DECLARES),graph.incoming(later,Relation.DECLARES));
                    if(source.contains("double")) assertNotSame(type(graph,first),type(graph,later));
                    else assertSame(type(graph,first),type(graph,later));
                    final var a=objects(graph,"a").getFirst();
                    assertTrue(targets(graph,a,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph,base(graph,a),Relation.REFERS_TO).isEmpty());
                    assertEquals(ComputedType.Kind.INT,type(graph,objects(graph,"tail").getFirst()).kind());
                }
            }
        }
    }

    @Test
    void distinctNamesSiblingScopesAndNonClassRepeatedAliasesKeepExistingBehavior() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("struct S{typedef int I; typedef I J; J a;}; struct T{typedef double I; I b;}; typedef int I; typedef int I; I c;");
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            assertEquals(ComputedType.Kind.INT,type(graph,objects(graph,"a").getFirst()).kind());
            assertEquals(ComputedType.Kind.DOUBLE,type(graph,objects(graph,"b").getFirst()).kind());
            assertEquals(ComputedType.Kind.INT,type(graph,objects(graph,"c").getFirst()).kind());
            final Graph macro=parser.parse("#define NAME I\nstruct S{typedef int I;typedef int NAME;I a;};");
            assertTrue(DiagnosticCollector.collect(macro).stream().noneMatch(d->d.code().equals(DiagnosticCodes.CLASS_TYPEDEF_REDECLARATION)));
            assertTrue(targets(macro,base(macro,objects(macro,"a").getFirst()),Relation.REFERS_TO).isEmpty());
            final Graph recovery=parser.parse("struct S{typedef int I; typedef int I; int bad( ;}; int tail;");
            assertTrue(DiagnosticCollector.collect(recovery).stream().noneMatch(d->d.code().equals(DiagnosticCodes.CLASS_TYPEDEF_REDECLARATION)));
        }
    }

    @Test
    void actualOrderLegacyAndContradictoryOwnerAreNotProof() throws Exception {
        try(var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            final Graph syntax=raw.parse(GOAT);
            final var aliases=objects(syntax,"I");final var first=aliases.getFirst();final var later=aliases.getLast();
            final int ordinal=first.property(Properties.TOKEN_ORDINAL).orElseThrow();
            for(final NameOrder order:List.of(NameOrder.ABSENT,new NameOrder(ordinal,ordinal+1),new NameOrder(ordinal-2,ordinal-1))) {
                final var replacement=new Declarator(later.fragment().orElseThrow(),later.name(),List.of(),null,order);
                final Graph changed=GraphTreeReplacer.replace(syntax,Map.of(later,replacement)).orElseThrow();
                final Graph indexed=GraphPassGroup.run(GraphPassGroup.run(changed,List.of(new ScopePass()),workers),List.of(new DeclarationPass()),workers);
                assertTrue(DiagnosticCollector.collect(indexed).isEmpty());
            }
            final Graph scoped=GraphPassGroup.run(syntax,List.of(new ScopePass()),workers);
            final var unit=(TranslationUnit)syntax.root();
            final Graph forged=scoped.edit().addEdge(scoped.scope(unit).orElseThrow(),later,Relation.DECLARES).create();
            final Graph indexed=GraphPassGroup.run(forged,List.of(new DeclarationPass()),workers);
            assertTrue(DiagnosticCollector.collect(indexed).isEmpty());
        }
    }

    @Test
    void actualNestedDeclaratorGroupsAndForgedOpeningToken() throws Exception {
        final String source="struct S{typedef int (*I)(int); typedef int ((*I))(int); I a;}; int tail;";
        try(var parser=new Parser(Language.CPP03);
            var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var aliases=objects(graph,"I");
                final var later=aliases.getLast();
                assertTrue(later.group().orElseThrow().group().isPresent());
                exactDiagnostic(graph,source,later,source.indexOf("I",source.indexOf("I")+1));
                assertSame(type(graph,aliases.getFirst()),type(graph,later));
                assertTrue(targets(graph,objects(graph,"a").getFirst(),Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,base(graph,objects(graph,"a").getFirst()),Relation.REFERS_TO).isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,objects(graph,"tail").getFirst()).kind());
            }
            final Graph syntax=raw.parse(source);
            final var later=objects(syntax,"I").getLast();
            final var group=later.group().orElseThrow();
            final var range=group.fragment().orElseThrow();
            final var physical=assertInstanceOf(StringSource.class,range.source());
            final var forged=new ParenthesizedDeclarator(physical.fragment(range.begin().offset()+1,range.end().offset()),
                group.operators(),group.group().orElse(null),group.suffixes());
            final Graph changed=GraphTreeReplacer.replace(syntax,Map.of(group,forged)).orElseThrow();
            final Graph indexed=GraphPassGroup.run(GraphPassGroup.run(changed,List.of(new ScopePass()),workers),List.of(new DeclarationPass()),workers);
            assertTrue(DiagnosticCollector.collect(indexed).isEmpty());
        }
    }

    @Test
    void selectedProductsUseOnlyExistingDeclarationPrerequisitesAndOff() throws Exception {
        for(final AnalysisResult result:List.of(AnalysisResult.DECLARATIONS,AnalysisResult.REFERS_TO,
            AnalysisResult.HAS_TYPE,AnalysisResult.CFG,AnalysisResult.SCOPES,AnalysisResult.DIAGNOSTICS)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(result).build())) {
                final Graph graph=parser.parse(GOAT);
                final boolean declaration=result==AnalysisResult.DECLARATIONS || result==AnalysisResult.REFERS_TO || result==AnalysisResult.HAS_TYPE;
                if(declaration) exactDiagnostic(graph,GOAT,objects(graph,"I").getLast(),GOAT.indexOf("I",GOAT.indexOf("I")+1));
                else assertTrue(DiagnosticCollector.collect(graph).isEmpty(),result.name());
                if(result==AnalysisResult.DECLARATIONS) {
                    assertTrue(targets(graph,objects(graph,"I").getFirst(),Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph,base(graph,objects(graph,"a").getFirst()),Relation.REFERS_TO).isEmpty());
                }
            }
        }
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build())) {
            final Graph graph=parser.parse(GOAT);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            assertTrue(targets(graph,objects(graph,"a").getFirst(),Relation.HAS_TYPE).isEmpty());
        }
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static List<Declarator> objects(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d->d.name().equals(name)).sorted(java.util.Comparator.comparingInt(d->d.fragment().orElseThrow().begin().offset())).toList();
    }
    private static Identifier base(final Graph graph,final Declarator node) {
        return assertInstanceOf(Declaration.class,graph.parent(node).orElseThrow()).typeIdentifier().orElseThrow();
    }
    private static List<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(e->e.relation()==relation).map(e->e.node()).toList();
    }
    private static ComputedType type(final Graph graph,final Node node) {
        final var types=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,types.size());
        return assertInstanceOf(ComputedType.class,types.getFirst());
    }
    private static void exactDiagnostic(final Graph graph,final String source,final Declarator later,final int offset) {
        final var diagnostics=DiagnosticCollector.collect(graph);assertEquals(1,diagnostics.size(),source);
        final var diagnostic=diagnostics.getFirst();
        assertEquals(DiagnosticCodes.CLASS_TYPEDEF_REDECLARATION,diagnostic.code());
        assertEquals(Diagnostic.Phase.SEMANTIC,diagnostic.phase());assertEquals(List.of("I"),diagnostic.parameters());
        final var span=diagnostic.fragment().orElseThrow();assertEquals(offset,span.begin().offset());assertEquals(offset+1,span.end().offset());
        assertEquals("I",source.substring(span.begin().offset(),span.end().offset()));
        assertEquals(List.of(diagnostic),targets(graph,later,Relation.HAS_DIAGNOSTIC));
    }
}
