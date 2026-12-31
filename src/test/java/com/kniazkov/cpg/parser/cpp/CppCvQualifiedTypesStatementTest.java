/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.3/1", title = "CV-Qualified Types", missing = {
    "CV variants of enumeration types and incomplete forms in unsupported scopes (tasks #422, #409, #492); initialization-derived array-bound refinement remains separate.",
    "Explicit target alignment contract for integral and character representation (task #514)"
})
class CppCvQualifiedTypesStatementTest {
    @Test
    void constVolatileAndUnqualifiedTypesHaveDistinctIdentityAndOneRepresentation() throws Exception {
        new CppCvQualifierTest().exactIssueExampleCanonicalizesConstAndVolatileWithoutChangingRepresentation();
    }

    @Test
    void sameIntegralRepresentationInBothTargetProfiles() throws Exception {
        new CppCvQualifierTest().qualifiedIntegralRepresentationFollowsBothExplicitTargetProfiles();
    }

    @Test
    void qualifiedClassVoidAndPointerLevelsRetainSemanticShape() throws Exception {
        new CppCvQualifierTest().qualifiedClassAndVoidElementsPreserveShapeAndDeclarationIdentity();
    }

    @Test
    void qualifiedPointerLevelsPreserveTheExactPointee() throws Exception {
        new CppCvQualifierTest().perStarQualifiersRetainRawOrderAndCanonicalPointerShapeAcrossGroupsAndHeaders();
    }

    @Test
    void directArraySuffixAndIndependentType() throws Exception {
        new CppArrayDeclaratorTest().sharedSpecifiersAndDigraphSuffixesPreserveIndependentDeclarators();
    }

    @Test
    void canonicalArrayCvQualificationFollowsElement() throws Exception {
        new CppArrayCvTest().allFourEffectiveSetsShareTheSameUnqualifiedArrayAndFollowSetInclusion();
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
    void namedClassCvSharesEarlyCanonicalAnchorAcrossVisibleDefinitions() throws Exception {
        new CppCanonicalClassPrefixTest().exactGoatAnchorsEarlyIdentityAndAllCvVariantsWithoutLateVisibility();
    }

    @Test
    void completionPreservesAllFourClassArrayAndCapturedUnknownBoundVariants() throws Exception {
        new CppCompletionOfTypesTest().everyCvVariantRetainsClassAndArrayIdentityAtActualCompletenessPoints();
    }
}
