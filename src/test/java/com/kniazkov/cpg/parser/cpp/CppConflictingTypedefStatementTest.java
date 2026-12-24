/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.3/4", title = "Conflicting Typedef Redefinitions", missing = {
    "Class or enumeration with the same name as a typedef naming a different type, in both declaration orders (tasks #391, #422)",
    "Conflicts in class scope and remaining namespace/function typedef contexts (tasks #391, #395, #377)"
})
class CppConflictingTypedefStatementTest {
    @Test
    void conflictsDoNotChangeEarlierAliasAndUnknownTypesDoNotGuess() throws Exception {
        final var evidence = new CppRepeatedTypedefTest();
        evidence.exactFixtureDiagnosesOnlyLaterConflictAndEarlierAliasRetainsItsType();
        evidence.exactCorpusRepeatAndConflictExamples();
        evidence.repeatedEquivalentAliasesChooseEarliestVisibleButConflictAndUnknownStopLookup();
        evidence.equivalentNamesInDifferentTargetProfilesAndIncludeOccurrencesStayLocal();
    }
}
