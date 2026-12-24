/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.10/2", title = "Reserved Identifiers", missing = {
    "Name reservation in named namespaces and language-linkage wrappers (tasks #395, #483)",
    "Contextual standard-library reserved names and explicitly reproducible library profile (task #554)"
})
class CppReservedIdentifiersStatementTest {

    @Test
    void ordinaryAndSingleUnderscoreBlockNamesAreRecognizedWithoutMandatoryDiagnostic() throws Exception {
        new CppIdentifierReservationTest().exactIssueExampleDistinguishesGlobalAndBlockNamesWithoutRejectingIdentifiers();
    }

    @Test
    void implementationReservedNamesAreObservedBySpellingAndScope() throws Exception {
        new CppIdentifierReservationTest().allUseReservationOverridesScopeAndCanonicalMacroSpellingIsUsed();
    }

    @Test
    void predefinedMacrosAreNotMistakenForForbiddenUserNames() throws Exception {
        new CppIdentifierReservationTest().predefinedMacrosRetainTheirLegalExpansionAndProtectedWriteDiagnostics();
    }
}
