/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7/2", title = "Declaration Scope", missing = {
    "Nested namespace and template declarative-region ownership (tasks #395, #550)"
})
class CppDeclarationScopeStatementTest {
    @Test
    void exactFixtureIndexesOnlyImmediateDeclarationsAndRestoresOuterName() throws Exception {
        new CppBlockScopesTest().exactFixtureIndexesOnlyImmediateDeclarationsAndRestoresOuterName();
    }

    @Test
    void declarationScopesOfClassFunctionAndNestedBlocksDoNotLeak() throws Exception {
        new CppBlockScopesTest().declarationScopesOfClassFunctionAndNestedBlocksDoNotLeak();
    }

    @Test
    void repeatedTranslationUnitsAndInvalidDeclaratorSlotsDoNotCreateForeignNames() throws Exception {
        new CppBlockScopesTest().repeatedTranslationUnitsAndInvalidDeclaratorSlotsDoNotCreateForeignNames();
    }
}
