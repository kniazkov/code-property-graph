/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.4/1", title = "String Literals", missing = {
    "Static storage and pointer validity (tasks #454, #444)"
})
class CppStringLiteralsStatementTest {
    @Test
    void actualParserAndGraphRoundTrip() throws Exception {
        new CppStringArrayTest().narrowWideArrayIdentityAndSizes();
    }
    @Test
    void explicitMultibyteArrayAndTerminator() throws Exception {
        final var evidence = new CppUtf8StringArrayTest();
        evidence.exactIssueFixtureAndMixedUnitProfiles();
        evidence.rawUnitsQuotesMacroConcatenationAndEveryUtf8Length();
    }
    @Test
    void rawOnlyArraySizeAndElementType() throws Exception {
        new CppRawStringArrayTest().exactFixtureProvesArraySizesWithoutAReplacementProjection();
    }
}
