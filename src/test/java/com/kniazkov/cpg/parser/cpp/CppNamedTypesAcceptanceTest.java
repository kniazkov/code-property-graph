/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Final acceptance of the original named-type scope, not a new language feature. */
class CppNamedTypesAcceptanceTest {
    @Test
    void exactOriginalGoatHasDistinctWrittenOccurrencesAndCanonicalTypes() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/named-class-occurrences.cpp"));
        assertEquals("struct S; class S { public: int x; }; union U { int n; char c; };\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final Graph original = parser.parse(source);
            for (final Graph graph : List.of(original, CppFunctionTypeTest.roundTrip(original))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                final var classes = unit.classes();
                assertEquals(classes, unit.declarations());
                assertEquals(3, classes.size());
                final var forward = classes.getFirst();
                final var definition = classes.get(1);
                final var union = classes.getLast();
                assertNotSame(forward, definition);
                assertEquals(List.of("S", "S", "U"), classes.stream().map(CppClass::name).toList());
                assertEquals(List.of(CppClass.Key.STRUCT, CppClass.Key.CLASS, CppClass.Key.UNION), classes.stream().map(CppClass::key).toList());
                assertEquals(List.of(false, true, true), classes.stream().map(CppClass::isDefinition).toList());
                assertEquals(List.of("struct S;", "class S { public: int x; };", "union U { int n; char c; };"),
                    classes.stream().map(n -> text(source, n)).toList());
                assertEquals(AccessLabel.Visibility.PUBLIC, forward.defaultVisibility());
                assertEquals(AccessLabel.Visibility.PRIVATE, definition.defaultVisibility());
                assertEquals(AccessLabel.Visibility.PUBLIC, union.defaultVisibility());
                assertEquals(AccessLabel.Visibility.PUBLIC, assertInstanceOf(AccessLabel.class, definition.members().getFirst()).visibility());
                assertTrue(forward.members().isEmpty());
                assertEquals("int x;", text(source, definition.members().getLast()));
                assertEquals(List.of("int n;", "char c;"), union.members().stream().map(n -> text(source, n)).toList());
                assertEquals(DeclarationKind.TYPE_DECLARATION, graph.declarationKind(forward).orElseThrow());
                assertEquals(DeclarationKind.TYPE_DEFINITION, graph.declarationKind(definition).orElseThrow());
                assertEquals(DeclarationKind.TYPE_DEFINITION, graph.declarationKind(union).orElseThrow());
                final var s = type(graph, forward);
                final var u = type(graph, union);
                assertSame(s, type(graph, definition));
                assertNotSame(s, u);
                assertEquals(List.of(forward), targets(graph, s, Relation.TYPE_DECLARATION));
                assertEquals(List.of(union), targets(graph, u, Relation.TYPE_DECLARATION));
                // The common CLASS computed shape does not encode physical layout.
                assertEquals(Map.of(Properties.TYPE_KIND, "CLASS"), s.properties());
                assertEquals(Map.of(Properties.TYPE_KIND, "CLASS"), u.properties());
                assertTrue(u.type().children().isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void acceptedSubtasksPreserveAllOriginalScopeAndResidualCriteria() throws Exception {
        final var syntax = new CppNamedClassOccurrenceTest();
        syntax.exactGoatAndDistinctForwardEmptyBodies();
        syntax.legacyBuilderAndForwardWithMembersNeverInventBody();
        syntax.negativeFormsRemainRecoveryAndPreserveNextIndependentDefinition();
        final var identity = new CppCanonicalClassPrefixTest();
        identity.exactGoatAnchorsEarlyIdentityAndAllCvVariantsWithoutLateVisibility();
        identity.repeatsAliasAndDuplicateBodyKeepEarlierProofAndRejectLaterPrefix();
        identity.visibleDefinitionGatesOnlyExistingMemberCallsAndFieldFlow();
        identity.independentTranslationUnitsAndBlockAliasShadowsKeepTypeIdentityLocal();
        identity.independentlySelectedReferenceAndTypeProductsUseTheSameVisiblePrefix();
        identity.duplicateDefinitionDoesNotInvalidateEarlierActualCallOrChooseLaterBody();
        final var elaborated = new CppElaboratedObjectDeclarationTest();
        elaborated.exactGoatPreservesWrittenKeyNameAndRejectsOnlyProvedMismatch();
        elaborated.exactOriginalNegativeAndPositiveMarkdownWitnessesRemainSeparate();
        final var anonymous = new CppAnonymousUnionTest();
        anonymous.exactGoatPreservesStaticAnonymousUnionAndRejectsExternWithoutLosingTail();
        anonymous.allOtherStandaloneGlobalStorageFormsAreRejectedAtTheirWrittenKeyword();
        anonymous.publicFieldsDoNotInjectBindingsAndLocalDeclarationsRemainValid();
        anonymous.aWrittenUnionMemberPreventsGuessingEarlierConflictingOuterName();
        anonymous.tentativeTypeAndNamedCallDoNotResolveThroughAConflictingOpaqueMember();
        anonymous.syntaxCloneAndSelectedProductsRetainNoInventedNameOrOuterBinding();
    }
}
