/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1/2", title = "Longest Decl-Specifier Sequence", missing = {
    "Named result types and other recursive function declarator contexts (tasks #372, #375)"
})
class CppLongestDeclSpecifierStatementTest {
    @Test
    void t1ExactAliasParameterAndModifiableCharacter() throws Exception {
        new CppReferenceResearchTest().longestSpecifierSequenceSeparatesAliasAndParameterBeforeAnalysis();
        new CppNamedParameterTest().writingCharacterAndReassigningConstPointerAreDistinct();
        new CppNamedParameterTest().exactCorpusAndMacroNamedParameterPreserveActualToken();
    }

    @Test
    void t2MissingDeclaratorAndRecovery() throws Exception {
        new CppReferenceResearchTest().missingNameAndDirectCvReferenceRecoverAndHistoricalAliasCompositionUsesActualTypes();
    }

    @Test
    void actualScopeAndSpecifierOrder() throws Exception {
        new CppNamedParameterTest().parameterNameBoundaryAndNearestActualAliasAreIndependent();
    }
    @Test
    void namedExplicitTypeIdRetainsTheActualBaseToken() throws Exception {
        new CppExplicitTypeIdTest().aliasCvAndAbstractModifiersReuseCanonicalTypes();
        new CppExplicitTypeIdTest().shadowedMissingAndConflictingTypeEvidenceNeverFallsBackToValue();
    }
    @Test
    void contextualTypeIdUsesActualDeclarationBoundary() throws Exception {
        final var evidence = new CppContextualSizeofTest();
        evidence.declarationsAndParametersUseActualBoundaryBeforeAndAfterTheirName();
        evidence.controlledClausesAndNestedReplacementsPreserveChosenChildren();
    }
}
