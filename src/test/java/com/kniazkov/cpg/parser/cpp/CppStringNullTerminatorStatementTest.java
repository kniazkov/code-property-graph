/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.4/4", title = "Null Terminator for String Literals")
class CppStringNullTerminatorStatementTest {
    @Test
    void actualParserAndGraphRoundTrip() throws Exception {
        new CppStringArrayTest().literalTerminationAndSubscripts();
    }
    @Test
    void explicitMultibyteArrayAndTerminator() throws Exception {
        final var evidence = new CppUtf8StringArrayTest();
        evidence.exactIssueFixtureAndMixedUnitProfiles();
        evidence.rawUnitsQuotesMacroConcatenationAndEveryUtf8Length();
    }
    @Test
    void rawOnlyTerminationAfterConcatenationAndSubscript() throws Exception {
        new CppRawStringArrayTest().rawPartsAndKnownEmptyUnitsSurviveMacroAndNodeReplacement();
    }
}
