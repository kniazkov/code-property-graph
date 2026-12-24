/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.2/1", title = "Reference Declarators", missing = {
    "Historical typedef and template qualification/collapsing rules; exact edition evidence and dependent lookup (tasks #367, #547)",
    "Reference types in parameter and function-result recursive declarators (tasks #372, #375)",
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
    void historicalResearchBindsPlainAliasButDefersComposition() throws Exception {
        new CppReferenceResearchTest().missingNameAndDirectCvReferenceRecoverWhilePlainAliasBindsAndHistoricalCompositionIsDeferred();
    }
}
