/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.3/5", title = "CV Notation and Arrays", missing = {
    "Corpus const-element aggregate initializer and its stored result (task #477)"
})
class CppCvNotationAndArraysStatementTest {
    @Test
    void exactConstArrayFixtureRetainsElementQualification() throws Exception {
        new CppArrayCvTest().exactFixtureAppliesConstToElementAndPublishesCanonicalUnqualifiedArray();
    }

    @Test
    void allFourSetsAndRelativeArrayOrderingFollowTheElementSet() throws Exception {
        new CppArrayCvTest().allFourEffectiveSetsShareTheSameUnqualifiedArrayAndFollowSetInclusion();
    }

    @Test
    void multidimensionalAndUnknownBoundArraysHaveCanonicalCounterparts() throws Exception {
        new CppArrayCvTest().multidimensionalAndUnknownBoundsRetainEveryDimensionWhenUnqualified();
    }

    @Test
    void pointerQualificationIsIndependentAndMalformedShapeIsNotEvidence() throws Exception {
        new CppArrayCvTest().cvNeverLeaksAcrossPointerPointeeOrArrayLayers();
        new CppArrayCvTest().malformedOrDetachedArrayElementChainIsNotEffectiveQualificationEvidence();
    }
    @Test
    void deepArrayAndInvalidVoidElementPreserveCanonicalShapeAndRecovery() throws Exception {
        new CppArrayCvTest().longArrayChainAndInvalidQualifiedVoidElementRemainBounded();
    }
    @Test
    void subscriptPreservesExactElementTypeAndWrittenContext() throws Exception {
        new CppSubscriptTest().digraphConstAndPointerElementsRetainTypeButNoFabricatedIndexedWrite();
    }

    @Test
    void arrayTypedefBaseHasCanonicalEffectiveElementQualification() throws Exception {
        new CppTypedefAliasTest().arrayAliasCvVariantsPreserveBoundsElementsAndCanonicalUnqualifiedIdentity();
    }
    @Test
    void repeatedTypedefsUseCanonicalQualifiedCompoundIdentity() throws Exception {
        new CppRepeatedTypedefTest().cvPointerArrayAndPlainReferenceAliasesCompareByExactCanonicalType();
    }
}
