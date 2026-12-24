/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.4.1/1", title = "Ordered Unqualified Lookup", missing = {
    "Lookup order for remaining named-type contexts, function candidates, class contexts, namespaces, using directives, and inheritance (tasks #372, #375, #380, #393, #395, #400, #417)",
    "Unresolved-name diagnostics in proven complete contexts (task #439; incomplete source contexts remain unresolved)"
})
class CppOrderedUnqualifiedLookupStatementTest {
    @Test
    void firstMatchingScope() throws Exception {
        new CppGlobalVisibilityTest().firstMatchingScopeStopsEvenForIncompatibleOrAmbiguousCandidates();
        new CppGlobalVisibilityTest().failedTypeCheckDoesNotRetryOuterLookupAndLaterUseRecovers();
    }
    @Test
    void exactCorpusInnerName() throws Exception {
        new CppGlobalVisibilityTest().corpusGlobalNameHasRootScopeAndInnerNameHidesGlobal();
    }
    @Test
    void undefinedName() throws Exception {
        new CppGlobalVisibilityTest().globalInitializersAndUndefinedNamesDoNotGetLaterOrInventedTargets();
    }
    @Test
    void namedBaseVisibilityUsesDeclarationOrderAndFirstMatchingScope() throws Exception {
        final var evidence = new CppTypedefAliasTest();
        evidence.chainNestedScopeAndAmbiguousIncompatibleOrUnknownNamesDoNotGuess();
        evidence.aliasesRetainMacroIncludeAndTranslationUnitIdentity();
    }
    @Test
    void externalAlternativeChoiceUsesActualOrderAndScope() throws Exception {
        final var evidence = new CppExternalAlternativeTest();
        evidence.exactIssueAndGlobalValuesResolveOnlyTheProvenCategory();
        evidence.globalOrderIncludeOrderAndIndependentTranslationUnits();
        evidence.nearestCategoriesAndUnresolvedPotentialNamesDoNotLeak();
    }
}
