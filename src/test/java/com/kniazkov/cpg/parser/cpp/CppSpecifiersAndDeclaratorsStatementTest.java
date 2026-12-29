/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8/2", title = "Specifiers and Declarators", missing = {
    "Remaining function qualifiers and mixed declaration forms (tasks #376, #551)"
})
class CppSpecifiersAndDeclaratorsStatementTest {
    @Test
    void baseSpecifierAndIndividualPointerSyntaxAreSeparate() throws Exception {
        new CppIndependentDeclaratorTypesTest().exactIssueFixtureHasThreeIndependentSyntaxShapesAndCanonicalRecursiveTypes();
    }

    @Test
    void storageQualifiersAndInitializerDoNotModifyAdjacentDeclarators() throws Exception {
        new CppIndependentDeclaratorTypesTest().storageAndBaseQualifiersDoNotBecomePointerLayerMetadataOrContaminateNeighbors();
    }

    @Test
    void groupedDeclaratorsPreserveEachNameAndItsRecursiveType() throws Exception {
        new CppGroupedDeclaratorTest().exactFixtureHasDifferentGroupingButCanonicalPointerIdentity();
        new CppGroupedDeclaratorTest().nestedGroupsKeepIndependentCvLevelsAndSharedSpecifiersAtFileAndBlockScope();
    }

    @Test
    void actualAddressInitializerRetainsItsBoundObjectAndTypedPointer() throws Exception {
        new CppAddressOfTest().fileScopeInitializationAndPrefixDistinctFromBinaryAmpersand();
    }

    @Test
    void referenceOperatorKeepsIndependentDeclaratorTypeAndReferredToCv() throws Exception {
        new CppReferenceDeclaratorTest().exactFixtureHasCanonicalReferenceAndReferenceToPointerWithGrouping();
        new CppReferenceDeclaratorTest().independentReferenceAndPointerOperatorsApplyBaseAndCvAtCorrectLevel();
    }

    @Test
    void directArraySuffixAndIndependentType() throws Exception {
        new CppArrayDeclaratorTest().exactFixtureSeparatesWrittenBoundFromCanonicalArrayIdentity();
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
        new CppComplexFunctionResultTest().aliasesNestedParametersComplexPrototypesAndIndependentModifiersStayCanonical();
    }
}
