/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3/2", title = "Specifier Application to Declarator-Ids", missing = {
    "Friend and function-specifier application, including mixed declarator lists (tasks #432, #462, #551)",
    "Recursive declarator type construction and qualifiers (tasks #344, #345, #349)"
})
class CppSpecifierApplicationStatementTest {
    @Test
    void everyInitDeclaratorGetsTheSharedSpecifiersAndItsOwnType() throws Exception {
        new CppDeclarationSpecifierTest().sharedStorageAndTypedefApplyToEachValidNameWithoutMovingInitializers();
    }

    @Test
    void aBaseQualifierIsNotAnOuterPointerQualifier() throws Exception {
        new CppDeclarationSpecifierTest().writtenOrderAndCanonicalBaseRemainIndependentAcrossMacrosFunctionsAndParameters();
    }

}
