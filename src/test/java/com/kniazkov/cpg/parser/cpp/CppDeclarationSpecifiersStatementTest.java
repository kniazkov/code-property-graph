/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1/1", title = "Declaration Specifiers", missing = {
    "Function-specifier syntax and constraints (task #462)",
    "Friend declaration specifier syntax (task #432)"
})
class CppDeclarationSpecifiersStatementTest {
    @Test
    void storageClassAndTypedefAreDistinctWrittenSpecifiers() throws Exception {
        new CppDeclarationSpecifierTest().sharedStorageAndTypedefApplyToEachValidNameWithoutMovingInitializers();
    }

    @Test
    void intermixedSpecifiersPreserveWrittenOrderAndCanonicalBase() throws Exception {
        new CppDeclarationSpecifierTest().writtenOrderAndCanonicalBaseRemainIndependentAcrossMacrosFunctionsAndParameters();
    }

}
