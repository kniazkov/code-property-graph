/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.4/5", title = "String Escape Meaning and Size", missing = {
    "Raw-only execution units without a Unicode projection (task #571)"
})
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
}
