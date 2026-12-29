/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.4/1", title = "Array Declarators", missing = {
    "General integral constant expression bounds, including named constants and promotions (tasks #419, #429, #465)",
    "Function element proof through unresolved functional typedefs (task #377) and abstract class element types (task #563)",
    "Corpus aggregate initializer and remaining size-expression conversion/layout (tasks #475, #477, #514, #465)"
})
class CppArrayDeclaratorsStatementTest {
    @Test
    void exactFixtureSeparatesWrittenBoundFromCanonicalArrayIdentity() throws Exception {
        new CppArrayDeclaratorTest().exactFixtureSeparatesWrittenBoundFromCanonicalArrayIdentity();
    }

    @Test
    void knownBadBoundsAreNotIncompleteAndUnknownProofIsNotInvented() throws Exception {
        new CppArrayDeclaratorTest().knownBadBoundsAreNotIncompleteAndUnknownProofIsNotInvented();
    }

    @Test
    void incompleteDefinitionAndImpossibleElementsRemainDistinct() throws Exception {
        new CppArrayDeclaratorTest().incompleteDefinitionAndImpossibleElementsRemainDistinct();
    }

    @Test
    void exactTargetArithmeticAndMalformedBoundRecovery() throws Exception {
        new CppArrayDeclaratorTest().exactTargetArithmeticAndMalformedBoundRecovery();
    }

    @Test
    void recursiveArrayPointerReferenceAndCvTypesUseActualOperatorOrder() throws Exception {
        new CppArrayDeclaratorTest().recursiveArrayPointerReferenceAndCvTypesUseActualOperatorOrder();
    }

    @Test
    void canonicalArrayCvQualificationFollowsElement() throws Exception {
        new CppArrayCvTest().multidimensionalAndUnknownBoundsRetainEveryDimensionWhenUnqualified();
    }

    @Test
    void subscriptPreservesExactElementTypeAndWrittenContext() throws Exception {
        new CppSubscriptTest().exactTwoDimensionalFixtureRetainsArrayRowAndElementWithTwoConsumerConversions();
    }

    @Test
    void arrayTypedefBaseHasCanonicalEffectiveElementQualification() throws Exception {
        new CppTypedefAliasTest().arrayAliasCvVariantsPreserveBoundsElementsAndCanonicalUnqualifiedIdentity();
    }
    @Test
    void repeatedTypedefsUseCanonicalQualifiedCompoundIdentity() throws Exception {
        new CppRepeatedTypedefTest().cvPointerArrayAndPlainReferenceAliasesCompareByExactCanonicalType();
    }
    @Test
    void recursiveFunctionSuffixSyntaxRemainsIndependentOfCanonicalTypes() throws Exception {
        new CppRecursiveFunctionDeclaratorTest().namedRecursiveFunctionAndArrayLayersKeepWrittenOrderAndOneName();
    }

    @Test
    void canonicalFunctionPointerObjectsAndIndependentDeclarators() throws Exception {
        new CppFunctionPointerObjectTest().incompleteSignaturesInvalidArrayAndBadBoundDoNotInventTypes();
    }

    @Test
    void canonicalComplexResultAndFunctionReferenceLayers() throws Exception {
        new CppComplexFunctionResultTest().invalidDirectFunctionArrayOrReferenceToVoidLeavesFollowingResultAvailable();
    }

    @Test
    void recursiveFunctionResultRestrictionHasExactDiagnosticAndNoFalseType() throws Exception {
        new CppFunctionResultRestrictionsTest().aliasesAndWrappedFunctionOrArrayResultsRemainDistinctAndCanonical();
    }
}
