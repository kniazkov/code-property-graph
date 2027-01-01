/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3/4", title = "Declarations of the Same Unqualified Name", missing = {
    "Enumeration-name and enumerator hiding (tasks #422, #424), and class-name hiding beyond independently verified direct ordinary lexical buckets remain unproved; T3 and the direct class/object/function witnesses establish coexistence and hiding without a false conflict or merge, not all hiding contexts",
    "Function template redeclarations and overload identity are not established (task #550 for narrow template syntax; template semantic analysis is outside this stage)",
    "Other storage/linkage, same-region type compatibility including incomplete arrays and unsupported object/callable shapes, and cross-unit identity (tasks #455, #456, #461, #486); general overload conversions and ADL remain separate (tasks #435–#437)"
})
class CppSameUnqualifiedNameStatementTest {
    private static final Path CORPUS = Path.of("specifications/cpp/03/tests/3.3-4");
    static final String CLASS_OBJECT_WITNESS = "class Hidden {}; int Hidden; int main(){return 0;}";

    @Test
    void t1ExactCompatibleDefinitionAndExternDenoteOneEntity() throws Exception {
        checkCompatibleObjectCorpus(CORPUS.resolve("t_3_3_4_001.cpp"));
    }

    @Test
    void t2ExactIncompatibleDefinitionsAreDiagnosedAndNeverMerged() throws Exception {
        final var path = CORPUS.resolve("t_3_3_4_002.fail.cpp");
        final var source = Files.readString(path);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(new StringSource(path.toString(),source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var value = objects(graph,"value");
                assertEquals(2,value.size());
                assertEquals(List.of("int value;","double value;"),value.stream()
                    .map(item -> text(source,graph.parent(item).orElseThrow())).toList());
                assertEquals(List.of(DeclarationKind.DEFINITION,DeclarationKind.DEFINITION),value.stream()
                    .map(item -> graph.declarationKind(item).orElseThrow()).toList());
                assertEquals(ComputedType.Kind.INT,type(graph,value.getFirst()).kind());
                assertEquals(ComputedType.Kind.DOUBLE,type(graph,value.getLast()).kind());
                assertTrue(value.stream().allMatch(item -> graph.declarationEntity(item).isEmpty()
                    && targets(graph,item,Relation.HAS_ENTITY).isEmpty()));
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.conflictingObjectType"),errors.stream().map(Diagnostic::code).toList());
                final var error = errors.getFirst();
                assertEquals(List.of("value"),error.parameters());
                final var actual = error.fragment().orElseThrow();
                final var expected = value.getLast().fragment().orElseThrow();
                assertEquals(path.toString(),actual.source().name());
                assertEquals(expected.begin(),actual.begin());
                assertEquals(expected.end(),actual.end());
                assertEquals("value",text(source,error));
                assertEquals("0",text(source,CppFunctionTypeTest.returned(function(graph,"main"))));
            }
        }
    }

    @Test
    void t3TextualClassAndObjectWitnessCoexistsWithoutFalseConflictOrEntity() throws Exception {
        // T3 has no independent corpus .cpp. This legal witness realizes the
        // stated coexistence rule, not the deferred elaborated-name lookup.
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(CLASS_OBJECT_WITNESS);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                final var clazz = assertInstanceOf(CppClass.class,unit.declarations().getFirst());
                final var object = objects(graph,"Hidden").getFirst();
                assertEquals("Hidden",clazz.name());
                assertEquals("class Hidden {};",text(CLASS_OBJECT_WITNESS,clazz));
                assertEquals("int Hidden;",text(CLASS_OBJECT_WITNESS,graph.parent(object).orElseThrow()));
                assertEquals("Hidden",text(CLASS_OBJECT_WITNESS,object));
                assertEquals(DeclarationKind.TYPE_DEFINITION,graph.declarationKind(clazz).orElseThrow());
                assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(object).orElseThrow());
                final var scope = graph.scope(unit).orElseThrow();
                assertEquals(List.of(scope),List.copyOf(graph.incoming(clazz,Relation.DECLARES)));
                assertEquals(List.of(scope),List.copyOf(graph.incoming(object,Relation.DECLARES)));
                assertEquals(ComputedType.Kind.INT,type(graph,object).kind());
                for (final var occurrence : List.of(clazz,object)) {
                    assertTrue(graph.declarationEntity(occurrence).isEmpty());
                    assertTrue(targets(graph,occurrence,Relation.HAS_ENTITY).isEmpty());
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertEquals("0",text(CLASS_OBJECT_WITNESS,CppFunctionTypeTest.returned(function(graph,"main"))));
            }
        }
    }

    @Test
    void originalEntityIssueProvesNormalizedFunctionsAndIndependentCallOccurrence() throws Exception {
        // Keep the original issue's fixture distinct from the statement
        // vectors. Reuse the actual assertion methods for regression proof,
        // not a substitute source with preselected call resolution.
        final var functions = new CppFunctionEntityTest();
        functions.exactIssueThreeOccurrencesOneEntityOneDefinitionAndNoMergedAst();
        functions.normalizedArraysFunctionsCvAndAliasShareEntityButDistinctOverloadsDoNot();
        functions.returnOnlyConflictIsPreciseAndNeverCreatesFalseEntityEvenWithDiagnosticsOff();
        functions.entityOnlyProductStaysIndependentAndExactCallsConsumeEntities();
        functions.sameNamesInDifferentUnitsNeverShareEntityAndWorkerOrderingIsStable();
        functions.unknownDamagedVariadicAndStorageBucketsDoNotClaimUniqueness();
        final var objects = new CppObjectEntityTest();
        objects.exactIssueRetainsBothOccurrencesTypesAndClassificationAfterJson();
        objects.initializedExternDefinesButPureExternNeverDoesAndDuplicatesDoNotChoose();
        objects.canonicalPointerQualifiedPointeeArrayAndTypedefIdentityAndMismatch();
        objects.unsupportedDamagedMixedAndOtherScopesAreNotMerged();
        objects.sameNameInDifferentUnitsHasSeparateEntityAndStableSerialization();
    }

    @Test
    void actualDirectMixedRegionPreservesDistinctClassAndNonTypeIdentities() throws Exception {
        CppMixedHidingStatementTest.additionalSameRegionIdentity();
    }

    static void checkCompatibleObjectCorpus(final Path path) throws Exception {
        final var source = Files.readString(path);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(new StringSource(path.toString(),source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                final var value = objects(graph,"value");
                assertEquals(2,value.size());
                final var first = value.getFirst();
                final var second = value.getLast();
                assertNotSame(first,second);
                final var declarations = value.stream().map(item -> graph.parent(item).orElseThrow()).toList();
                assertEquals(List.of("int value;","extern int value;"),declarations.stream()
                    .map(item -> text(source,item)).toList());
                assertEquals(List.of(DeclarationKind.DEFINITION,DeclarationKind.DECLARATION_ONLY),value.stream()
                    .map(item -> graph.declarationKind(item).orElseThrow()).toList());
                for (final var occurrence : value) {
                    assertEquals("value",text(source,occurrence));
                    assertEquals(path.toString(),occurrence.fragment().orElseThrow().source().name());
                    assertSame(unit,graph.parent(graph.parent(occurrence).orElseThrow()).orElseThrow());
                }
                assertTrue(first.fragment().orElseThrow().end().offset() < second.fragment().orElseThrow().begin().offset());
                final var entity = graph.declarationEntity(first).orElseThrow();
                assertSame(entity,graph.declarationEntity(second).orElseThrow());
                assertEquals(DeclarationEntity.Kind.OBJECT,entity.kind());
                assertEquals("value",entity.name());
                assertEquals(value,graph.entityOccurrences(entity));
                assertSame(graph.scope(unit).orElseThrow(),graph.entityScope(entity).orElseThrow());
                assertEquals(List.of(entity),targets(graph,first,Relation.HAS_ENTITY));
                assertEquals(List.of(entity),targets(graph,second,Relation.HAS_ENTITY));
                assertSame(type(graph,first),type(graph,second));
                assertSame(type(graph,first),graph.entityType(entity).orElseThrow());
                assertEquals(ComputedType.Kind.INT,graph.entityType(entity).orElseThrow().kind());
                assertSame(first,graph.entityDefinition(entity).orElseThrow());
                assertEquals(List.of(first),targets(graph,entity,Relation.ENTITY_DEFINITION));
                assertTrue(graph.parent(entity).isEmpty() && entity.fragment().isEmpty());
                // Occurrence-level lookup intentionally retains its former
                // ambiguity instead of fabricating a target from the new entity.
                final var uses = graph.treeNodes().stream().filter(Variable.class::isInstance)
                    .map(Variable.class::cast).filter(item -> item.name().equals("value")).toList();
                assertEquals(2,uses.size());
                assertTrue(uses.stream().allMatch(item -> targets(graph,item,Relation.REFERS_TO).isEmpty()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    static List<Declarator> objects(final Graph graph, final String name) {
        final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
        return unit.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .flatMap(group -> group.declarators().stream()).filter(item -> name.equals(item.name())).toList();
    }
}
