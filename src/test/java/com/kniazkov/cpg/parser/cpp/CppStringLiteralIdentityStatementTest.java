/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.4/2", title = "String Literal Identity and Modification", missing = {
    "Actual pointer comparison after array decay, without selecting a storage identity (task #444)",
    "Actual copy into a modifiable array initialized by a string and subsequent write (tasks #475, #445)",
    "Undefined access after qualifier removal with proven string origin, distinct from the direct const type error (tasks #370, #447)"
})
class CppStringLiteralIdentityStatementTest {
    @Test
    void distinctOccurrencesAndDirectLiteralWrite() throws Exception {
        new CppStringLiteralWriteTest().exactIssueFixturePreservesSeparateOccurrencesAndReportsConstAccess();
    }

    @Test
    void groupedAccessAndMutableArrayControl() throws Exception {
        final var evidence = new CppStringLiteralWriteTest();
        evidence.groupedCommutedCompoundAndUnknownRhsWritesDoNotBecomeValid();
        evidence.macroOccurrencesAndRawOnlyWideLiteralKeepTheSameConstPolicy();
        evidence.mutableArrayIsNotTheLiteralEvenWhenItsWrittenInitializerIsAString();
    }
}
