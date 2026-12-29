/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

/** Evidence of the original statement and independent witnesses, not replacement corpus sources. */
@Statement(corpus = "cpp/03", id = "8.3.5/7", title = "Function Typedefs", missing = {
    "The cv-qualified function typedef restrictions are not generalized: non-static member function types and top-level aliases of another cv-function typedef (#414), and pointer-to-member target types (#412).",
    "Reference binding and conversions for function designators (#448), class-key/default-access scope (#385), and mixed declaration lists containing function aliases (#551) remain distinct from the fixed alias proof.",
    "T1 retains two distinct equivalent occurrences and the original call syntax; unifying redeclarations and definitions and selecting one call target requires #379 and #380. GCC/Clang independently execute T1; no CPG runtime evaluation is claimed.",
    "Implicit function decay is not inferred; typing indirect calls (#381) and broader candidate/overload selection (#380) are outside this exact direct-call/address subset."
})
class CppFunctionTypedefsStatementTest {
    @Test
    void t1OriginalSourceRetainsBothEquivalentOccurrencesAndUnresolvedCall() throws Exception {
        new CppFunctionTypedefTypeTest().exactOriginalCorpusAliasPrototypeAndDefinitionAgreeButCallRemainsDeferred();
    }

    @Test
    void t2LiteralMarkdownVectorIsRejectedOnlyAfterAliasProof() throws Exception {
        new CppInvalidFunctionAliasTest().exactIssueAndOriginalT2RetainActualHeaderBeforeAndAfterProof();
    }

    @Test
    void independentRuleWitnessesCoverOriginalIssueAndFourAcceptedParts() throws Exception {
        final var typedefs = new CppFunctionTypedefTypeTest();
        typedefs.exactFixtureSharesCanonicalFunctionTypeAcrossChainAndEquivalentAlias();
        typedefs.parametersAdjustBareAliasesAndKeepReferenceAndPointerWrappersDistinct();
        final var declarations = new CppFunctionAliasDeclarationTest();
        declarations.exactIssueKeepsAliasFunctionAndStructRecovery();
        declarations.classMembersAndLocalPrototypeKeepSingleActualNameAndNoCopiedParameters();
        final var invalid = new CppInvalidFunctionAliasTest();
        invalid.initializerIsRejectedOnlyForProvedBareFunctionAliases();
        invalid.lexicalProofHandlesClassBlockShadowConflictAndLaterNames();
        final var calls = new CppFunctionAliasCallTest();
        calls.exactParentAndChildInputsHaveOneCanonicalFunctionPointerAndDirectCall();
        calls.computedSlotsNotWrittenSyntaxDetermineArityAndExactTypes();
        calls.duplicateDeclarationsAndDefinitionAreDistinctAndNeverArbitrarilyChosen();
        calls.incompatibleFunctionPointerInitializerKeepsActualAddressAndReportsOnlyProvedMismatch();
    }
}
