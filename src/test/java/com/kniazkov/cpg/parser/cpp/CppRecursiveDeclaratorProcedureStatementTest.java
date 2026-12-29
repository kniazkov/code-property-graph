/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3/3", title = "Declaration Form and Recursive Procedure", missing = {
    "Remaining illegal derived forms, function qualifiers and function typedefs (tasks #376, #377)"
})
class CppRecursiveDeclaratorProcedureStatementTest {
    @Test
    void cvQualifierOfEachPointerLevelRemainsIndependent() throws Exception {
        new CppCvQualifierTest().perStarQualifiersRetainRawOrderAndCanonicalPointerShapeAcrossGroupsAndHeaders();
    }

    @Test
    void recursivePointerLevelsUseCanonicalTypeElements() throws Exception {
        new CppIndependentDeclaratorTypesTest().exactIssueFixtureHasThreeIndependentSyntaxShapesAndCanonicalRecursiveTypes();
    }

    @Test
    void recursiveConstructionWorksInParametersAndIndependentLocalDeclarators() throws Exception {
        new CppIndependentDeclaratorTypesTest().localAndParameterTypesReuseSameCanonicalNodesDespitePermutationAndSeparateDeclarations();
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
        new CppArrayDeclaratorTest().recursiveArrayPointerReferenceAndCvTypesUseActualOperatorOrder();
    }

    @Test
    void recursiveFunctionSuffixSyntaxRemainsIndependentOfCanonicalTypes() throws Exception {
        new CppRecursiveFunctionDeclaratorTest().namedRecursiveFunctionAndArrayLayersKeepWrittenOrderAndOneName();
    }
    @Test
    void commonRecursiveCallableHeader() throws Exception {
        new CppCommonFunctionDeclaratorTest().actualParameterScopeAndReturnedPrototypeRemainIndependentInDefinitionAndMethod();
    }

    @Test
    void canonicalFunctionPointerObjectsAndIndependentDeclarators() throws Exception {
        new CppFunctionPointerObjectTest().exactIssueDistinguishesFunctionObjectArrayAndQualifiedPointer();
    }

    @Test
    void canonicalComplexResultAndFunctionReferenceLayers() throws Exception {
        new CppComplexFunctionResultTest().exactIssueSeparatesReferenceObjectReferenceResultAndNestedFunctionPointer();
    }
}
