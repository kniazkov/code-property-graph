/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.2/1", title = "Reference Declarators", missing = {
    "Historical reference qualification in dependent template typedef contexts (task #547; edition caveat in #348)",
    "General reference parameter forms, reference binding and remaining invalid derived forms (tasks #376, #448)",
    "T1 actual reference binding and use of the referent, including pointer/address and DFG semantics (tasks #448, #449)"
})
class CppReferenceDeclaratorsStatementTest {
    @Test
    void directReferenceAndReferenceToPointerHaveExactDeclaredTypes() throws Exception {
        new CppReferenceDeclaratorTest().exactFixtureHasCanonicalReferenceAndReferenceToPointerWithGrouping();
    }

    @Test
    void referenceHasNoOwnCvAndImpossibleCombinationsHaveNoType() throws Exception {
        new CppReferenceDeclaratorTest().independentReferenceAndPointerOperatorsApplyBaseAndCvAtCorrectLevel();
        new CppReferenceDeclaratorTest().impossibleReferenceTypeAndDirectCvAreDiagnosedAtActualOperators();
    }

    @Test
    void historicalResearchUsesUnionRuleAndPreservesDirectReferenceErrors() throws Exception {
        new CppReferenceResearchTest().missingNameAndDirectCvReferenceRecoverAndHistoricalAliasCompositionUsesActualTypes();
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

    @Test
    void canonicalComplexResultAndFunctionReferenceLayers() throws Exception {
        new CppComplexFunctionResultTest().aliasesNestedParametersComplexPrototypesAndIndependentModifiersStayCanonical();
    }
}
