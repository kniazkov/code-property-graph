/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.7/5", title = "Visibility of Names")
class CppVisibilityOfNamesStatementTest {
    @Test
    void identicalPhysicalOffsetsAcrossIncludesAndNamedCallsUseTranslationOrder() throws Exception {
        new CppDeclarationVisibilityTest().identicalPhysicalOffsetsAcrossIncludesAndNamedCallsUseTranslationOrder();
        new CppDeclarationVisibilityTest().namedCallDoesNotSeeLaterIncludeOccurrence();
    }

    @Test
    void oneMacroInvocationCanContainSeveralOrderedOccurrences() throws Exception {
        new CppDeclarationVisibilityTest().oneMacroInvocationCanContainSeveralOrderedOccurrences();
    }

    @Test
    void discardedArgumentsUseActualErrorPlaceholderNotInventedOrdinals() throws Exception {
        new CppDeclarationVisibilityTest().discardedArgumentsUseActualErrorPlaceholderNotInventedOrdinals();
    }
    @Test
    void firstMatchingScopeBlocksOuterCandidatesAndRestoresVisibility() throws Exception {
        new CppGlobalVisibilityTest().firstMatchingScopeStopsEvenForIncompatibleOrAmbiguousCandidates();
        new CppGlobalVisibilityTest().failedTypeCheckDoesNotRetryOuterLookupAndLaterUseRecovers();
        new CppGlobalVisibilityTest().exactFixtureAndHeaderPlacementPreserveOnlyVisibleTargets();
    }
}
