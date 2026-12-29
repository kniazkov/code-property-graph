/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3/2", title = "Specifier Application to Declarator-Ids", missing = {
    "Friend and function-specifier application, including mixed declarator lists (tasks #432, #462, #551)",
    "Remaining function qualifiers and illegal derived forms (task #376)"
})
class CppSpecifierApplicationStatementTest {
    @Test
    void perLevelCvDefinesDistinctTypesWithoutSharingSyntax() throws Exception {
        new CppCvQualifierTest().perStarQualifiersRetainRawOrderAndCanonicalPointerShapeAcrossGroupsAndHeaders();
    }

    @Test
    void sharedSpecifiersDoNotBecomeIndividualPointerLayers() throws Exception {
        new CppIndependentDeclaratorTypesTest().storageAndBaseQualifiersDoNotBecomePointerLayerMetadataOrContaminateNeighbors();
    }

    @Test
    void everyInitDeclaratorGetsTheSharedSpecifiersAndItsOwnType() throws Exception {
        new CppDeclarationSpecifierTest().sharedStorageAndTypedefApplyToEachValidNameWithoutMovingInitializers();
    }

    @Test
    void aBaseQualifierIsNotAnOuterPointerQualifier() throws Exception {
        new CppDeclarationSpecifierTest().writtenOrderAndCanonicalBaseRemainIndependentAcrossMacrosFunctionsAndParameters();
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
