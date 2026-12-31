/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppArrayCompletionTest {
    @Test
    void exactGoatRetainsWrittenBoundsAndCanonicalClassAcrossCompletion() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/array-completion.cpp"));
        assertEquals("struct S; extern S data[2]; struct S { int v; }; extern int a[]; int a[3];\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit) graph.root();
                final var data = type(graph,objects(unit,"data").getFirst());
                assertEquals(BigInteger.TWO,data.arrayBound().orElseThrow());
                final var leaf = element(graph,data);
                assertSame(type(graph,unit.classes().getFirst()),leaf);
                assertSame(leaf,type(graph,unit.classes().getLast()));
                assertEquals(List.of(unit.classes().getFirst()),targets(graph,leaf,Relation.TYPE_DECLARATION));
                check(graph,objects(unit,"a"),1);
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void bothOrdersAndCapturedAliasesRetainExactTypes() throws Exception {
        final String source = "typedef int A[]; A* p; extern A a; int a[3]; A* q; "
            + "extern int a[]; int b[4]; extern int b[]; extern volatile int v[]; volatile int v[2]; "
            + "extern int nested[][2]; int nested[3][2]; extern int only[]; extern int only[];";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit) graph.root();
                final var a = objects(unit,"a");
                check(graph,a,1);
                check(graph,objects(unit,"b"),0);
                check(graph,objects(unit,"v"),1);
                check(graph,objects(unit,"nested"),1);
                final var alias = type(graph,objects(unit,"A").getFirst());
                assertSame(alias,type(graph,a.getFirst()));
                assertSame(alias,type(graph,a.getLast()));
                assertTrue(alias.arrayBound().isEmpty());
                final var p = type(graph,objects(unit,"p").getFirst());
                assertSame(p,type(graph,objects(unit,"q").getFirst()));
                assertSame(alias,element(graph,p));
                assertEquals(CvQualifiers.VOLATILE,element(graph,type(graph,objects(unit,"v").getLast())).qualifiers());
                assertEquals(BigInteger.TWO,element(graph,type(graph,objects(unit,"nested").getLast())).arrayBound().orElseThrow());
                noEntities(graph,objects(unit,"only"));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void incompatibleBoundsAndElementsNeverMergeEvenWhenUnknownBoundIsFirst() throws Exception {
        final String source = "extern int a[]; int a[2]; extern int a[3]; "
            + "extern int b[]; double b[2]; extern int c[][2]; int c[3][4]; "
            + "extern volatile int d[]; int d[2]; extern int e[]; int e[2]; int e[2];";
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var unit = (TranslationUnit) graph.root();
                    for (final String name : List.of("a","b","c","d")) noEntities(graph,objects(unit,name));
                    final var e = objects(unit,"e");
                    final var entity = graph.declarationEntity(e.getFirst()).orElseThrow();
                    assertEquals(e,graph.entityOccurrences(entity));
                    assertTrue(graph.entityDefinition(entity).isEmpty());
                    final var errors = DiagnosticCollector.collect(graph,level);
                    if (level == DiagnosticLevel.OFF) assertTrue(errors.isEmpty());
                    else {
                        assertEquals(List.of("a","b","c","d","e"),errors.stream().map(d -> d.parameters().getFirst()).toList());
                        assertEquals(List.of("type.conflictingObjectType","type.conflictingObjectType",
                            "type.conflictingObjectType","type.conflictingObjectType","scope.duplicateObjectDefinition"),
                            errors.stream().map(Diagnostic::code).toList());
                        for (final var error : errors) {
                            final var last = objects(unit,error.parameters().getFirst()).getLast();
                            assertEquals(last.fragment().orElseThrow().begin(),error.fragment().orElseThrow().begin());
                            assertEquals(last.fragment().orElseThrow().end(),error.fragment().orElseThrow().end());
                        }
                    }
                }
            }
        }
    }

    @Test
    void unsupportedFormsAndIndependentUnitsNeverAcquireRefinement() throws Exception {
        final String source = "extern int a[]; static int a[3]; extern int b[]; int b[]; "
            + "extern const int c[]; const int c[3]={1,2,3}; "
            + "typedef int I[]; extern I* p; int (*p)[3]; extern int mix[]; int mix(int); "
            + "extern int damaged[]; Missing damaged[3]; extern int good[]; int good[3];";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parseProject(List.of(new StringSource("a.cpp",source),
                new StringSource("b.cpp","extern int good[]; int good[4];"))))) {
                final var units = ((Project)graph.root()).translationUnits();
                for (final String name : List.of("a","b","c","p","mix","damaged")) noEntities(graph,objects(units.getFirst(),name));
                check(graph,objects(units.getFirst(),"good"),1);
                check(graph,objects(units.getLast(),"good"),1);
                assertNotSame(graph.declarationEntity(objects(units.getFirst(),"good").getFirst()).orElseThrow(),
                    graph.declarationEntity(objects(units.getLast(),"good").getFirst()).orElseThrow());
            }
        }
    }

    @Test
    void selectedTypeAndReferenceProductsDoNotPublishEntities() throws Exception {
        final String source = "extern int a[]; int a[3];";
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.HAS_TYPE,AnalysisResult.REFERS_TO).build());
             var entities = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.DECLARATION_ENTITIES).build())) {
            final var graph = parser.parse(source);
            final var a = objects((TranslationUnit)graph.root(),"a");
            noEntities(graph,a);
            assertTrue(type(graph,a.getFirst()).arrayBound().isEmpty());
            assertEquals(BigInteger.valueOf(3),type(graph,a.getLast()).arrayBound().orElseThrow());
            final var selected = entities.parse(source);
            check(selected,objects((TranslationUnit)selected.root(),"a"),1);
        }
    }

    @Test
    void malformedReadbackCannotChooseUnknownOrInventedTypeOrMembership() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("extern int a[]; int a[3]; extern int a[]; int other[4];");
            final var unit = (TranslationUnit)graph.root();
            final var a = objects(unit,"a");
            final var entity = graph.declarationEntity(a.getFirst()).orElseThrow();
            final var unknown = type(graph,a.getFirst());
            final var actual = type(graph,a.get(1));
            final var other = objects(unit,"other").getFirst();
            final var malformed = List.of(
                graph.edit().addEdge(entity,unknown,Relation.ENTITY_TYPE).create(),
                graph.edit().addEdge(entity,type(graph,other),Relation.ENTITY_TYPE).create(),
                graph.edit().addEdge(other,entity,Relation.HAS_ENTITY).create(),
                graph.edit().addEdge(unknown,type(graph,other),Relation.TYPE_ELEMENT).create(),
                graph.edit().addEdge(actual,unknown,Relation.TYPE_UNQUALIFIED).create());
            for (final var bad : malformed) {
                rejected(bad,entity,a.getFirst());
            }
            // Single (not duplicate) wrong ENTITY_TYPE, and missing member or element.
            rejected(without(graph,entity,actual,Relation.ENTITY_TYPE).addEdge(entity,unknown,Relation.ENTITY_TYPE).create(),
                entity,a.getFirst());
            rejected(without(graph,a.getLast(),entity,Relation.HAS_ENTITY).create(),entity,a.getFirst());
            rejected(without(graph,unknown,element(graph,unknown),Relation.TYPE_ELEMENT).create(),entity,a.getFirst());
            final var clone = new ComputedType(ComputedType.Kind.ARRAY,CvQualifiers.NONE,BigInteger.valueOf(3));
            rejected(without(graph,entity,actual,Relation.ENTITY_TYPE)
                .addEdge(clone,element(graph,actual),Relation.TYPE_ELEMENT)
                .addEdge(entity,clone,Relation.ENTITY_TYPE).create(),entity,a.getFirst());
        }
    }

    private static void rejected(final Graph bad, final DeclarationEntity entity, final Declarator occurrence) {
        assertTrue(bad.declarationEntity(occurrence).isEmpty());
        assertTrue(bad.entityOccurrences(entity).isEmpty());
        assertTrue(bad.entityDefinition(entity).isEmpty());
    }

    private static Graph.Builder without(final Graph graph, final Node source, final Node target, final Relation relation) {
        final var builder = Graph.builder().setRoot(graph.root());
        for (final var node : graph.nodes()) {
            for (final var edge : graph.edges(node)) {
                if (node != source || edge.node() != target || edge.relation() != relation) {
                    builder.addEdge(node,edge.node(),edge.relation());
                }
            }
            graph.properties(node).forEach((key,value) -> {
                if (!node.type().properties().contains(key)) copy(builder,node,key,value);
            });
        }
        return builder;
    }

    @SuppressWarnings("unchecked")
    private static <T> void copy(final Graph.Builder builder, final Node node, final Property<T> key, final Object value) {
        builder.addProperty(node,key,(T)value);
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,CppFunctionTypeTest.roundTrip(graph));
    }

    private static List<Declarator> objects(final TranslationUnit unit, final String name) {
        return unit.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .flatMap(group -> group.declarators().stream()).filter(item -> item.name().equals(name)).toList();
    }

    private static void noEntities(final Graph graph, final List<Declarator> declarations) {
        assertFalse(declarations.isEmpty());
        for (final var occurrence : declarations) {
            assertTrue(graph.declarationEntity(occurrence).isEmpty());
            assertTrue(targets(graph,occurrence,Relation.HAS_ENTITY).isEmpty());
        }
    }

    private static void check(final Graph graph, final List<Declarator> group, final int definition) {
        final var entity = graph.declarationEntity(group.getFirst()).orElseThrow();
        final var complete = type(graph,group.get(definition));
        assertEquals(group,graph.entityOccurrences(entity));
        assertSame(group.get(definition),graph.entityDefinition(entity).orElseThrow());
        assertSame(complete,graph.entityType(entity).orElseThrow());
        assertTrue(complete.arrayBound().isPresent());
        for (final var occurrence : group) {
            assertSame(entity,graph.declarationEntity(occurrence).orElseThrow());
            assertEquals(List.of(entity),targets(graph,occurrence,Relation.HAS_ENTITY));
            assertSame(element(graph,complete),element(graph,type(graph,occurrence)));
            if (occurrence != group.get(definition)) {
                assertTrue(type(graph,occurrence).arrayBound().isEmpty());
                assertNotSame(complete,type(graph,occurrence));
            }
        }
    }
}
