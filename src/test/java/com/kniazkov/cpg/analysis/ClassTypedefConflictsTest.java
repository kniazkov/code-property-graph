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
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ClassTypedefConflictsTest {
    private record Case(String source, String later, boolean classLater) { }

    @Test
    void bothOrdersWithExactActualLaterNameAndUnmergedTypes() throws Exception {
        final List<Case> cases=List.of(
            new Case("struct F{}; typedef int F; F ambiguous; int tail;","int F;",false),
            new Case("typedef int F; struct F{}; F ambiguous; int tail;","struct F{}",true),
            new Case("struct F; typedef int F; int tail;","int F;",false),
            new Case("typedef int F; class F; int tail;","class F;",true),
            new Case("struct G{}; struct F{}; typedef G F; int tail;","G F;",false),
            new Case("struct G{}; typedef G F; struct F{}; int tail;","struct F{}",true),
            new Case("struct F{}; typedef F *F; int tail;","*F;",false),
            new Case("typedef int *F; struct F{}; int tail;","struct F{}",true));
        try(var parser=new Parser(Language.CPP03)) {
            for(final Case input:cases) for(final Graph graph:variants(parser.parse(input.source()))) {
                final CppClass clazz=classes(graph,"F").getFirst();
                final Declarator alias=find(graph,"F");
                assertNotSame(type(graph,clazz),type(graph,alias),input.source());
                final var later=input.classLater()?clazz:alias;
                final int offset=input.source().indexOf(input.later())+input.later().indexOf('F');
                assertDiagnostic(graph,later,offset,DiagnosticCodes.CONFLICTING_CLASS_TYPEDEF);
                for(final Declarator ambiguous:declarations(graph,"ambiguous")) {
                    assertTrue(targets(graph,ambiguous,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph,group(graph,ambiguous).typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                }
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            }
        }
    }

    @Test
    void matchingClassAliasAndPreviousF1F2StayExact() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("typedef struct F {} F; F value; int tail;\n",
                "typedef struct F{} F; struct F* p; F value; int tail;",
                "struct F{}; typedef F F; int tail;","struct F; typedef F F; struct F{}; int tail;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    final var alias=find(graph,"F");final var clazz=classes(graph,"F").getFirst();
                    assertSame(type(graph,clazz),type(graph,alias));assertTrue(DiagnosticCollector.collect(graph).isEmpty(),source);
                    for(final var value:declarations(graph,"value")) assertSame(type(graph,alias),type(graph,value));
                    for(final var p:declarations(graph,"p")) {
                        assertEquals(Set.of(clazz),targets(graph,group(graph,p).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                        assertEquals(Set.of(type(graph,clazz)),targets(graph,type(graph,p),Relation.TYPE_ELEMENT));
                    }
                }
            }
        }
    }

    @Test
    void repeatedOrdinaryAliasesKeepExistingDiagnosticAndScopeRules() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final String member="struct S{typedef int F; typedef int F;}; int tail;";
            final String mixed="typedef struct F{} F; typedef int F; int tail;";
            for(final String source:List.of(member,mixed,"typedef int F; typedef long F; int tail;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    assertDiagnostic(graph,declarations(graph,"F").getLast(),source.lastIndexOf("F;"),
                        source.equals(member)?DiagnosticCodes.CLASS_TYPEDEF_REDECLARATION:DiagnosticCodes.CONFLICTING_TYPEDEF);
                    assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                }
            }
            final Graph allowed=parser.parse("typedef int F; typedef int F; F value; int tail;");
            assertTrue(DiagnosticCollector.collect(allowed).isEmpty());assertSame(type(allowed,find(allowed,"F")),type(allowed,find(allowed,"value")));
        }
    }

    @Test
    void separateScopeUnknownAndRecoveryDoNotProduceCollision() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("struct F{}; struct S{typedef int F; F value;}; int tail;",
                "struct F{}; void f(){typedef int F; F value;} int tail;",
                "typedef Unknown F; struct F{}; int tail;",
                "struct F{int ; garbage @ }; typedef int F; int tail;",
                "typedef struct {} Box; struct Box* p; int tail;",
                "struct S{typedef struct A{} A; struct A* q;}; int tail;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    assertTrue(DiagnosticCollector.collect(graph).stream().noneMatch(d->d.code().equals(DiagnosticCodes.CONFLICTING_CLASS_TYPEDEF)),source);
                    assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                    if(source.contains("Box")) assertTrue(targets(graph,find(graph,"p"),Relation.HAS_TYPE).isEmpty());
                }
            }
        }
    }

    @Test
    void provedEarlierConflictIsIndependentOfLaterUnknownAlias() throws Exception {
        final String source="struct F{}; typedef int F; typedef Unknown F; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var aliases=declarations(graph,"F");
                assertDiagnostic(graph,aliases.getFirst(),source.indexOf("F;"),DiagnosticCodes.CONFLICTING_CLASS_TYPEDEF);
                assertTrue(targets(graph,aliases.getLast(),Relation.HAS_TYPE).isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            }
            final String macro="#define NAME F\nstruct F{}; typedef int NAME; int tail;";
            assertTrue(DiagnosticCollector.collect(parser.parse(macro)).stream()
                .noneMatch(d->d.code().equals(DiagnosticCodes.CONFLICTING_CLASS_TYPEDEF)));
        }
    }

    @Test
    void selectedModesPublishOnlyTheirExistingProductsAndReadbackPreservesRange() throws Exception {
        final String source="typedef int F; struct F{}; int tail;";
        for(final AnalysisResult mode:List.of(AnalysisResult.DECLARATIONS,AnalysisResult.SCOPES,AnalysisResult.DIAGNOSTICS,
            AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.DECLARATION_ENTITIES,AnalysisResult.CFG)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                for(final Graph graph:variants(parser.parse(source))) {
                    if(mode==AnalysisResult.HAS_TYPE || mode==AnalysisResult.DECLARATION_ENTITIES) {
                        assertDiagnostic(graph,classes(graph,"F").getFirst(),source.indexOf("F{}"),DiagnosticCodes.CONFLICTING_CLASS_TYPEDEF);
                    } else {
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty(),mode.name());
                    }
                }
            }
        }
    }

    @Test
    void malformedOrForeignImportedClaimsDoNotCreateDiagnostic() throws Exception {
        final String source="struct Other{}; struct F{}; typedef int F; int tail;";
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build());
            var workers=Executors.newSingleThreadExecutor()) {
            final Graph original=parser.parse(source);
            final Declarator alias=find(original,"F");
            final CppClass clazz=classes(original,"F").getFirst();
            for(final String mode:List.of("missingAlias","foreignAlias","missingClass","wrongPoint")) {
                final var builder=Graph.builder().setRoot(original.root());
                for(final Node n:original.nodes()) {
                    for(final var edge:original.edges(n)) if(edge.relation()!=Relation.DECLARES
                        || !(edge.node()==alias && List.of("missingAlias","foreignAlias").contains(mode)
                            || edge.node()==clazz && mode.equals("missingClass"))) builder.addEdge(n,edge);
                    for(final var p:original.properties(n).entrySet()) if(n.property(p.getKey()).isEmpty()
                        && !(n==clazz && p.getKey().equals(Properties.DECLARATION_OFFSET) && mode.equals("wrongPoint")))
                        add(builder,n,p.getKey(),p.getValue());
                }
                if(mode.equals("foreignAlias")) builder.addEdge(original.scope(classes(original,"Other").getFirst()).orElseThrow(),alias,Relation.DECLARES);
                if(mode.equals("wrongPoint")) builder.addProperty(clazz,Properties.DECLARATION_OFFSET,clazz.fragment().orElseThrow().begin().offset());
                for(final Graph graph:variants(builder.create())) {
                    final Graph analyzed=GraphPassGroup.run(graph,List.of(new DeclarationTypePass()),workers);
                    assertTrue(DiagnosticCollector.collect(analyzed).stream().noneMatch(d->d.code().equals(DiagnosticCodes.CONFLICTING_CLASS_TYPEDEF)),mode);
                }
            }
        }
    }

    private static void assertDiagnostic(final Graph graph, final Node anchor, final int offset, final String code) {
        final var diagnostics=DiagnosticCollector.collect(graph);assertEquals(1,diagnostics.size());
        final Diagnostic d=diagnostics.getFirst();
        assertEquals(code,d.code());assertEquals(Diagnostic.Phase.SEMANTIC,d.phase());
        assertEquals(Diagnostic.Severity.ERROR,d.severity());assertEquals(List.of("F"),d.parameters());
        assertEquals(offset,d.fragment().orElseThrow().begin().offset());assertEquals(offset+1,d.fragment().orElseThrow().end().offset());
        assertEquals(Set.of(d),targets(graph,anchor,Relation.HAS_DIAGNOSTIC));
    }

    private static List<CppClass> classes(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(CppClass.class::isInstance).map(CppClass.class::cast)
            .filter(clazz->clazz.name().equals(name)).sorted(java.util.Comparator.comparingInt(clazz->clazz.fragment().orElseThrow().begin().offset())).toList();
    }
    private static List<Declarator> declarations(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d->d.name().equals(name)).sorted(java.util.Comparator.comparingInt(d->d.fragment().orElseThrow().begin().offset())).toList();
    }
    private static Declarator find(final Graph graph,final String name) { return declarations(graph,name).getFirst(); }
    private static Declaration group(final Graph graph,final Declarator d) { return (Declaration)graph.parent(d).orElseThrow(); }
    private static Set<Node> targets(final Graph graph,final Node n,final Relation relation) {
        return graph.edges(n).stream().filter(e->e.relation()==relation).map(e->e.node()).collect(java.util.stream.Collectors.toSet());
    }
    private static ComputedType type(final Graph graph,final Node n) {
        final var targets=targets(graph,n,Relation.HAS_TYPE);assertEquals(1,targets.size());return (ComputedType)targets.iterator().next();
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static <T> void add(final Graph.Builder b,final Node n,final Property<T> key,final Object value) { b.addProperty(n,key,key.valueType().cast(value)); }
}
