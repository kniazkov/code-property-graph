/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.5.1/1", title = "cv-Qualifier Declarations")
class CppCvQualifierDeclarationsStatementTest {
    @Test
    void validCvDeclarationsRetainWrittenAndComputedTypes() throws Exception {
        new CppCvQualifierTest().exactIssueExampleCanonicalizesConstAndVolatileWithoutChangingRepresentation();
    }

    @Test
    void emptyCvDeclarationListDoesNotInventAnEntity() throws Exception {
        new CppCvQualifierTest().allCvCombinationsRequireAnInitDeclaratorButUnnamedParametersRemainValid();
    }

    @Test
    void duplicateCvAndEmptyLocalListsRecoverExactly() throws Exception {
        new CppCvQualifierTest().duplicateQualifiersAndEmptyCvInitListAreDiagnosedWithoutInventedNames();
    }

}
