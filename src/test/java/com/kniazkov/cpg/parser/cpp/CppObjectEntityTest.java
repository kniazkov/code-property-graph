/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DeclarationEntityPass;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.GraphPassGroup;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class CppObjectEntityTest {
    private static final Path CORPUS = Path.of("specifications/cpp/03/tests/3.3-4");

    @Test
    void exactIssueRetainsBothOccurrencesTypesAndClassificationAfterJson() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/object-entities.cpp"));
        assertEquals("extern int n; int n;\nextern int m; double m;\n",source);
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var n = occurrences(graph,"n");
                    final var entity = oneEntity(graph,n);
                    assertEquals(List.of(DeclarationKind.DECLARATION_ONLY,DeclarationKind.DEFINITION),
                        n.stream().map(item -> graph.declarationKind(item).orElseThrow()).toList());
                    assertEquals(List.of("n","n"),n.stream().map(item -> text(source,item)).toList());
                    assertEquals(List.of("extern int n;","int n;"),n.stream()
                        .map(item -> text(source,graph.parent(item).orElseThrow())).toList());
                    assertSame(n.getLast(),graph.entityDefinition(entity).orElseThrow());
                    assertSame(type(graph,n.getFirst()),type(graph,n.getLast()));
                    assertEquals(ComputedType.Kind.INT,graph.entityType(entity).orElseThrow().kind());
                    assertTrue(entity.fragment().isEmpty() && graph.parent(entity).isEmpty() && entity.type().children().isEmpty());
                    final var m = occurrences(graph,"m");
                    assertNoEntities(graph,m);
                    assertEquals(2,m.size());
                    assertEquals(ComputedType.Kind.INT,type(graph,m.getFirst()).kind());
                    assertEquals(ComputedType.Kind.DOUBLE,type(graph,m.getLast()).kind());
                    if (level == DiagnosticLevel.OFF) {
                        assertTrue(DiagnosticCollector.collect(graph,level).isEmpty());
                    } else {
                        final var error = assertSingleDiagnostic(graph,"type.conflictingObjectType","m");
                        assertSameRange(m.getLast(),error);
                    }
                }
            }
        }
    }

    @Test
    void originalCorpusT1AndT2AreUsedWithoutChangingReferenceSelection() throws Exception {
        final String positive = Files.readString(CORPUS.resolve("t_3_3_4_001.cpp"));
        final String negative = Files.readString(CORPUS.resolve("t_3_3_4_002.fail.cpp"));
        try (var parser = new Parser(Language.CPP03);
             var selected = new Parser(ParserConfiguration.builder(Language.CPP03)
                 .analysis(AnalysisResult.HAS_TYPE,AnalysisResult.REFERS_TO).build());
             var calls = new Parser(ParserConfiguration.builder(Language.CPP03)
                 .analysis(AnalysisResult.CALLS,AnalysisResult.HAS_TYPE,AnalysisResult.REFERS_TO).build())) {
            final var before = selected.parse(positive);
            final var selectedCalls = calls.parse(positive);
            final var raw = parser.parse(positive);
            // CALLS now consumes the entity product even on a unit with no
            // calls. The independent type/reference plan still excludes it.
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw),
                    selectedCalls,CppFunctionTypeTest.roundTrip(selectedCalls))) {
                final var value = occurrences(graph,"value");
                assertEquals(List.of(DeclarationKind.DEFINITION,DeclarationKind.DECLARATION_ONLY),
                    value.stream().map(item -> graph.declarationKind(item).orElseThrow()).toList());
                assertSame(value.getFirst(),graph.entityDefinition(oneEntity(graph,value)).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertEquals(referenceFacts(before,positive),referenceFacts(graph,positive));
            }
            assertTrue(before.nodes().stream().noneMatch(DeclarationEntity.class::isInstance));
            final var invalid = parser.parse(negative);
            for (final var graph : List.of(invalid,CppFunctionTypeTest.roundTrip(invalid))) {
                final var value = occurrences(graph,"value");
                assertEquals(2,value.size());
                assertNoEntities(graph,value);
                final var error = assertSingleDiagnostic(graph,"type.conflictingObjectType","value");
                assertSameRange(value.getLast(),error);
                assertEquals("double value;",text(negative,graph.parent(value.getLast()).orElseThrow()));
                assertTrue(function(graph,"main").bodyOptional().isPresent());
            }
        }
    }

    @Test
    void initializedExternDefinesButPureExternNeverDoesAndDuplicatesDoNotChoose() throws Exception {
        final String source = "extern int a; extern int a=1; extern int a; extern int b; extern int b; "
            + "int c; extern int c=2; int c=3; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var a = occurrences(graph,"a");
                assertEquals(List.of(DeclarationKind.DECLARATION_ONLY,DeclarationKind.DEFINITION,DeclarationKind.DECLARATION_ONLY),
                    a.stream().map(item -> graph.declarationKind(item).orElseThrow()).toList());
                assertSame(a.get(1),graph.entityDefinition(oneEntity(graph,a)).orElseThrow());
                final var b = occurrences(graph,"b");
                assertTrue(graph.entityDefinition(oneEntity(graph,b)).isEmpty());
                final var c = occurrences(graph,"c");
                final var entity = oneEntity(graph,c);
                assertTrue(graph.entityDefinition(entity).isEmpty());
                assertTrue(targets(graph,entity,Relation.ENTITY_DEFINITION).isEmpty());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("scope.duplicateObjectDefinition","scope.duplicateObjectDefinition"),
                    errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("c=2","c=3"),errors.stream().map(item -> text(source,item)).toList());
                assertTrue(errors.stream().allMatch(item -> item.parameters().equals(List.of("c"))));
                assertNoEntities(graph,occurrences(graph,"tail"));
            }
        }
    }

    @Test
    void canonicalPointerQualifiedPointeeArrayAndTypedefIdentityAndMismatch() throws Exception {
        final String source = "typedef int I; extern I p; int p; extern const int *q; const int *q; "
            + "extern int a[3]; int a[3]; extern int *r; double *r; extern int s[2]; int s[3]; "
            + "extern int u[]; int u[3]; extern const int c; const int c=1; "
            + "extern int * const t; int * const t=0; extern int *v; const int *v;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final String name : List.of("p","q","a")) {
                    final var values = occurrences(graph,name);
                    final var entity = oneEntity(graph,values);
                    assertSame(values.getLast(),graph.entityDefinition(entity).orElseThrow());
                }
                final var q = graph.entityType(oneEntity(graph,occurrences(graph,"q"))).orElseThrow();
                assertEquals(ComputedType.Kind.POINTER,q.kind());
                assertEquals(CvQualifiers.CONST,element(graph,q).qualifiers());
                final var a = graph.entityType(oneEntity(graph,occurrences(graph,"a"))).orElseThrow();
                assertEquals(java.math.BigInteger.valueOf(3),a.arrayBound().orElseThrow());
                for (final String name : List.of("r","s","c","t","v")) assertNoEntities(graph,occurrences(graph,name));
                final var u = occurrences(graph,"u");
                final var refined = graph.declarationEntity(u.getFirst()).orElseThrow();
                assertSame(refined,graph.declarationEntity(u.getLast()).orElseThrow());
                assertEquals(u,graph.entityOccurrences(refined));
                assertSame(u.getLast(),graph.entityDefinition(refined).orElseThrow());
                assertTrue(type(graph,u.getFirst()).arrayBound().isEmpty());
                assertSame(type(graph,u.getLast()),graph.entityType(refined).orElseThrow());
                assertEquals(java.math.BigInteger.valueOf(3),type(graph,u.getLast()).arrayBound().orElseThrow());
                assertNotSame(type(graph,u.getFirst()),type(graph,u.getLast()));
                assertSame(element(graph,type(graph,u.getFirst())),element(graph,type(graph,u.getLast())));
                assertEquals(List.of(refined),targets(graph,u.getFirst(),Relation.HAS_ENTITY));
                assertEquals(List.of(refined),targets(graph,u.getLast(),Relation.HAS_ENTITY));
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("r","s","v"),errors.stream().map(item -> item.parameters().getFirst()).toList());
                assertTrue(errors.stream().allMatch(item -> item.code().equals("type.conflictingObjectType")));
            }
        }
    }

    @Test
    void unsupportedDamagedMixedAndOtherScopesAreNotMerged() throws Exception {
        final String source = "extern int bad; int bad=1+; extern int unknown; Missing unknown; "
            + "extern int local; int local; void f(){int local; int local;} class C{public:int local;}; "
            + "static int internal; extern int internal; typedef int Alias; int Alias; "
            + "int mixed(int); int mixed; extern int okay; int okay;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                for (final String name : List.of("bad","unknown","internal","Alias","mixed")) {
                    assertNoEntities(graph,occurrences(graph,name));
                }
                final var local = occurrences(graph,"local");
                assertEquals(2,local.size());
                final var entity = oneEntity(graph,local);
                assertEquals(2,graph.entityOccurrences(entity).size());
                assertTrue(graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                    .filter(item -> item.name().equals("local") && !local.contains(item)).allMatch(item -> graph.declarationEntity(item).isEmpty()));
                assertTrue(graph.declarationEntity(function(graph,"mixed")).isEmpty());
                oneEntity(graph,occurrences(graph,"okay"));
            }
        }
    }

    @Test
    void sameNameInDifferentUnitsHasSeparateEntityAndStableSerialization() throws Exception {
        final var inputs = List.of(new StringSource("a.cpp","extern int n; int n;"),
            new StringSource("b.cpp","extern int n; int n;"));
        try (var serial = new Parser(ParserConfiguration.builder(Language.CPP03).maxWorkers(1).build());
             var parallel = new Parser(ParserConfiguration.builder(Language.CPP03).maxWorkers(3).build())) {
            final var raw = serial.parseProject(inputs);
            assertEquals(GraphSerializer.serialize(raw),GraphSerializer.serialize(parallel.parseProject(inputs)));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var units = assertInstanceOf(Project.class,graph.root()).translationUnits();
                final var a = oneEntity(graph,occurrences(units.getFirst(),"n"));
                final var b = oneEntity(graph,occurrences(units.getLast(),"n"));
                assertNotSame(a,b);
                assertNotSame(graph.entityScope(a).orElseThrow(),graph.entityScope(b).orElseThrow());
                assertSame(graph.entityType(a).orElseThrow(),graph.entityType(b).orElseThrow());
            }
        }
    }

    @Test
    void importedWrongMembershipTypeOrDefinitionCannotProjectFalseIdentity() throws Exception {
        try (var parser = new Parser(Language.CPP03); var workers = Executors.newFixedThreadPool(1)) {
            final var raw = parser.parse("extern int n; int n; double other;");
            final var members = occurrences(raw,"n");
            final var entity = oneEntity(raw,members);
            final var reindexed = GraphPassGroup.run(raw,List.of(new DeclarationEntityPass(true)),workers);
            assertSame(entity,oneEntity(reindexed,members));
            final var wrongDefinition = raw.edit().addEdge(entity,members.getFirst(),Relation.ENTITY_DEFINITION).create();
            assertTrue(wrongDefinition.entityDefinition(entity).isEmpty());
            final var wrongMember = raw.edit().addEdge(occurrences(raw,"other").getFirst(),entity,Relation.HAS_ENTITY).create();
            assertTrue(wrongMember.entityOccurrences(entity).isEmpty());
            final var otherEntity = new DeclarationEntity("n",DeclarationEntity.Kind.FUNCTION);
            final var wrongKind = raw.edit().addEdge(members.getFirst(),otherEntity,Relation.HAS_ENTITY).create();
            assertTrue(wrongKind.declarationEntity(members.getFirst()).isEmpty());
            assertTrue(wrongKind.entityOccurrences(entity).isEmpty());
        }
    }

    private static List<Declarator> occurrences(final Graph graph, final String name) {
        return occurrences(assertInstanceOf(TranslationUnit.class,graph.root()),name);
    }

    private static List<Declarator> occurrences(final TranslationUnit unit, final String name) {
        return unit.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .flatMap(group -> group.declarators().stream()).filter(item -> item.name().equals(name)).toList();
    }

    private static DeclarationEntity oneEntity(final Graph graph, final List<Declarator> members) {
        assertTrue(members.size() >= 2);
        final var entity = graph.declarationEntity(members.getFirst()).orElseThrow();
        assertEquals(DeclarationEntity.Kind.OBJECT,entity.kind());
        assertEquals(members.getFirst().name(),entity.name());
        assertEquals(members,graph.entityOccurrences(entity));
        final var scope = graph.entityScope(entity).orElseThrow();
        for (final var item : members) {
            assertSame(entity,graph.declarationEntity(item).orElseThrow());
            assertEquals(List.of(entity),targets(graph,item,Relation.HAS_ENTITY));
            assertSame(type(graph,item),graph.entityType(entity).orElseThrow());
            assertEquals(List.of(scope),List.copyOf(graph.incoming(item,Relation.DECLARES)));
            assertInstanceOf(Declaration.class,graph.parent(item).orElseThrow());
        }
        return entity;
    }

    private static void assertNoEntities(final Graph graph, final List<Declarator> members) {
        assertFalse(members.isEmpty());
        assertTrue(members.stream().allMatch(item -> graph.declarationEntity(item).isEmpty()
            && targets(graph,item,Relation.HAS_ENTITY).isEmpty()));
    }

    private static Diagnostic assertSingleDiagnostic(final Graph graph, final String code, final String name) {
        final var errors = DiagnosticCollector.collect(graph);
        assertEquals(List.of(code),errors.stream().map(Diagnostic::code).toList());
        final var error = errors.getFirst();
        assertEquals(List.of(name),error.parameters());
        return error;
    }

    private static void assertSameRange(final Node occurrence, final Diagnostic error) {
        final var expected = occurrence.fragment().orElseThrow();
        final var actual = error.fragment().orElseThrow();
        // JSON restores independent metadata source objects for fragments.
        assertEquals(expected.source().name(),actual.source().name());
        assertEquals(expected.begin(),actual.begin());
        assertEquals(expected.end(),actual.end());
    }

    private static List<String> referenceFacts(final Graph graph, final String source) {
        return graph.treeNodes().stream().flatMap(node -> graph.edges(node).stream()
            .filter(edge -> edge.relation() == Relation.REFERS_TO || edge.relation() == Relation.CALLS)
            .map(edge -> text(source,node)+":"+edge.relation()+":"+edge.node().fragment().orElseThrow().begin().offset()))
            .sorted().toList();
    }
}
