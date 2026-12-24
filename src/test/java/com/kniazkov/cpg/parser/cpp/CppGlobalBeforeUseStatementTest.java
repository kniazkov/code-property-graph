/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.4.1/4", title = "Declaration Before Use at Global Scope", missing = {
    "Global non-expression lookup in remaining named-type and other declarator contexts (tasks #372, #375)"
})
class CppGlobalBeforeUseStatementTest {
    @Test
    void earlierAndLaterGlobalInitializers() throws Exception {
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
