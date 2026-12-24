/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.3/2", title = "Typedef Redefinition in Non-Class Scope", missing = {
    "Repeated typedef identity in named namespaces and function typedef contexts (tasks #395, #377)",
    "Qualified reference-alias identity under historical reference rules (task #367)"
})
class CppTypedefRedefinitionStatementTest {
    @Test
    void repeatedNamesInNonClassScopeCompareCanonicalTypes() throws Exception {
        final var evidence = new CppRepeatedTypedefTest();
        evidence.exactCorpusRepeatAndConflictExamples();
        evidence.exactFixtureDiagnosesOnlyLaterConflictAndEarlierAliasRetainsItsType();
        evidence.cvPointerArrayAndPlainReferenceAliasesCompareByExactCanonicalType();
    }
}
