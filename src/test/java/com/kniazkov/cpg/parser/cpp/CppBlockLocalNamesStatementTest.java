/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.2/1", title = "Block-Local Names", missing = {
    "Complete declarator boundaries across macro/include occurrences rather than only physical simple names (task #361)"
})
class CppBlockLocalNamesStatementTest {
    @Test
    void pointOfSimpleDeclarationHidingAndOutOfBlockUsesAreConservative() throws Exception {
        new CppBlockScopesTest().pointOfSimpleDeclarationHidingAndOutOfBlockUsesAreConservative();
    }
}
