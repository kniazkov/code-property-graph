/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8/6", title = "Specifiers Apply to Each Declarator", missing = {
    "Friend and function-specifier application, including mixed declarator lists (tasks #432, #462, #551)",
    "Remaining function qualifiers and illegal derived forms (task #376)"
})
class CppSpecifiersEachDeclaratorStatementTest {
    @Test
    void perLevelCvDefinesDistinctTypesWithoutSharingSyntax() throws Exception {
        new CppCvQualifierTest().perStarQualifiersRetainRawOrderAndCanonicalPointerShapeAcrossGroupsAndHeaders();
    }

    @Test
    void sharedSpecifiersDoNotBecomeIndividualPointerLayers() throws Exception {
        new CppIndependentDeclaratorTypesTest().storageAndBaseQualifiersDoNotBecomePointerLayerMetadataOrContaminateNeighbors();
    }

    @Test
    void everyNameHasItsOwnTypeButSharesWrittenStorage() throws Exception {
        new CppDeclarationSpecifierTest().sharedStorageAndTypedefApplyToEachValidNameWithoutMovingInitializers();
    }

    @Test
    void oneStructuralListWithIndependentInitializerAndRecoveredSlot() throws Exception {
        new CppDeclarationSpecifierTest().conflictsHaveOnePrimaryDiagnosticAndRecoveredSlotsNeverInheritStorage();
    }

    @Test
    void groupedDeclaratorsPreserveEachNameAndItsRecursiveType() throws Exception {
        new CppGroupedDeclaratorTest().exactFixtureHasDifferentGroupingButCanonicalPointerIdentity();
        new CppGroupedDeclaratorTest().nestedGroupsKeepIndependentCvLevelsAndSharedSpecifiersAtFileAndBlockScope();
    }

    @Test
    void referenceOperatorKeepsIndependentDeclaratorTypeAndReferredToCv() throws Exception {
        new CppReferenceDeclaratorTest().exactFixtureHasCanonicalReferenceAndReferenceToPointerWithGrouping();
        new CppReferenceDeclaratorTest().independentReferenceAndPointerOperatorsApplyBaseAndCvAtCorrectLevel();
    }

    @Test
    void directArraySuffixAndIndependentType() throws Exception {
        new CppArrayDeclaratorTest().sharedSpecifiersAndDigraphSuffixesPreserveIndependentDeclarators();
    }

    @Test
    void commonRecursiveCallableHeader() throws Exception {
        new CppCommonFunctionDeclaratorTest().oldSuffixJsonStillWorksAndRecursiveHeaderCannotHaveTwoParameterOwners();
    }

    @Test
    void canonicalFunctionPointerObjectsAndIndependentDeclarators() throws Exception {
        new CppFunctionPointerObjectTest().aliasesAndNestedParametersShareCanonicalTypesEvenInReferencesOnlyMode();
    }

    @Test
    void canonicalComplexResultAndFunctionReferenceLayers() throws Exception {
        new CppComplexFunctionResultTest().expandedBaseCvIsNotLostAndReferenceReturningCallDoesNotClaimBinding();
    }
}
