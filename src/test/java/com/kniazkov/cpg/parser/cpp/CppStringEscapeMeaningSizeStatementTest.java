/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.4/5", title = "String Escape Meaning and Size")
class CppStringEscapeMeaningSizeStatementTest {
    @Test
    void actualParserAndGraphRoundTrip() throws Exception {
        new CppStringArrayTest().narrowWideArrayIdentityAndSizes();
    }
    @Test
    void explicitUtf8ProfileAndRawNumericUnits() throws Exception {
        final var evidence = new CppUtf8StringArrayTest();
        evidence.exactIssueFixtureAndMixedUnitProfiles();
        evidence.rawUnitsQuotesMacroConcatenationAndEveryUtf8Length();
        evidence.explicitStringProfileDoesNotChangeCharacterOrPreprocessorMappingAndUnknownRemainsUnknown();
    }
    @Test
    void rawNumericUnitsAndProjectionAreIndependent() throws Exception {
        final var evidence = new CppRawStringArrayTest();
        evidence.exactFixtureProvesArraySizesWithoutAReplacementProjection();
        evidence.targetDomainUcnValidityAndBoundedRecoveryAreIndependent();
        evidence.rawPartsAndKnownEmptyUnitsSurviveMacroAndNodeReplacement();
    }
    @Test
    void sharedCharacterAndStringEscapeSemantics() throws Exception {
        final var evidence = new CppRawCharacterUnitsTest();
        evidence.rawCharacterAndStringUnitsAgreeAcrossExplicitProfiles();
        evidence.rawUnitsKeepMulticharacterAndTargetDomainPolicy();
        evidence.numericStorageBypassesFallbackButDirectUcnAndPreprocessingRemainIndependent();
        evidence.simpleEscapesAndQuotesHaveTheSameActualTokenMeaning();
    }
}
