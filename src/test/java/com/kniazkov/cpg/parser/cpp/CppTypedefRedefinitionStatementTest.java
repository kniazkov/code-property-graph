/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.3/2", title = "Typedef Redefinition in Non-Class Scope", missing = {
    "Repeated typedef identity in named namespaces and remaining qualified function typedef contexts (tasks #395, #414)"
})
class CppTypedefRedefinitionStatementTest {
    @Test
    void repeatedNamesInNonClassScopeCompareCanonicalTypes() throws Exception {
        final var evidence = new CppRepeatedTypedefTest();
        evidence.exactCorpusRepeatAndConflictExamples();
        evidence.exactFixtureDiagnosesOnlyLaterConflictAndEarlierAliasRetainsItsType();
        evidence.cvPointerArrayAndPlainReferenceAliasesCompareByExactCanonicalType();
    }
    @Test
    void historicalReferenceAliasCvUsesReferentUnionAndDirectInvalidOperatorsStayInvalid() throws Exception {
        final var evidence = new CppHistoricalReferenceAliasTest();
        evidence.exactFixturePlainAliasAndHistoricalCvFormsUseActualReferentTypes();
        evidence.pointerAndArrayReferentsQualifyAtTheHistoricalReferentLevel();
        evidence.onlyAliasMediatedReferenceCompositionIsAllowedAndUnknownTypeStaysUnknown();
    }
    @Test
    void repeatedFixedFunctionTypedefsCompareActualSignatureInFullAndReferenceOnlyModes() throws Exception {
        new CppFunctionTypedefTypeTest().repeatedFunctionAliasesCompareExactTypeAndReferenceOnlyUsesSameProof();
    }
}
