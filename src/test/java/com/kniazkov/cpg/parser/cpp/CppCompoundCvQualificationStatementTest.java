/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.3/2", title = "CV-Qualification of Compound Types", missing = {
    "Canonical function compound qualification and function type qualifiers (tasks #373, #375)"
})
class CppCompoundCvQualificationStatementTest {

    @Test
    void pointerToConstDoesNotQualifyPointerItself() throws Exception {
        new CppPointerCvLayersTest().exactIssueFixtureDistinguishesConstPointeeFromConstPointer();
    }

    @Test
    void qualifiersStayOnSeparateInnerAndOuterPointerComponents() throws Exception {
        new CppPointerCvLayersTest().nestedPointerLayersKeepOrderAcrossCanonicalSpellingMacrosAndHeaderTypes();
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
    void canonicalArrayCvQualificationFollowsElement() throws Exception {
        new CppArrayCvTest().cvNeverLeaksAcrossPointerPointeeOrArrayLayers();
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
    void historicalReferenceAliasCvUsesReferentUnionAndDirectInvalidOperatorsStayInvalid() throws Exception {
        final var evidence = new CppHistoricalReferenceAliasTest();
        evidence.exactFixturePlainAliasAndHistoricalCvFormsUseActualReferentTypes();
        evidence.pointerAndArrayReferentsQualifyAtTheHistoricalReferentLevel();
        evidence.onlyAliasMediatedReferenceCompositionIsAllowedAndUnknownTypeStaysUnknown();
    }
    @Test
    void recursiveFunctionSuffixSyntaxRemainsIndependentOfCanonicalTypes() throws Exception {
        new CppRecursiveFunctionDeclaratorTest().cvAndReferencePrefixesRemainSeparateFromFunctionSuffixes();
    }
}
