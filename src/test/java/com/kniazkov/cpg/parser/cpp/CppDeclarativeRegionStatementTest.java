/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3/1", title = "Declarative Region and Scope", missing = {
    "Additional declarative regions in namespace/template syntax (tasks #395, #550)"
})
class CppDeclarativeRegionStatementTest {
    @Test
    void exactFixtureIndexesOnlyImmediateDeclarationsAndRestoresOuterName() throws Exception {
        new CppBlockScopesTest().exactFixtureIndexesOnlyImmediateDeclarationsAndRestoresOuterName();
    }

    @Test
    void pointOfSimpleDeclarationHidingAndOutOfBlockUsesAreConservative() throws Exception {
        new CppBlockScopesTest().pointOfSimpleDeclarationHidingAndOutOfBlockUsesAreConservative();
    }
    @Test
    void preprocessedVisibilityAndHiding() throws Exception {
        final var evidence = new CppDeclarationVisibilityTest();
        evidence.identicalPhysicalOffsetsAcrossIncludesAndNamedCallsUseTranslationOrder();
        evidence.oneMacroInvocationCanContainSeveralOrderedOccurrences();
    }
    @Test
    void firstMatchingScopeBlocksOuterCandidatesAndRestoresVisibility() throws Exception {
        new CppGlobalVisibilityTest().firstMatchingScopeStopsEvenForIncompatibleOrAmbiguousCandidates();
        new CppGlobalVisibilityTest().failedTypeCheckDoesNotRetryOuterLookupAndLaterUseRecovers();
        new CppGlobalVisibilityTest().exactFixtureAndHeaderPlacementPreserveOnlyVisibleTargets();
    }
}
