/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.1/1", title = "Declarations", missing = {
    "Proven same-entity redeclaration, including compatible occurrences in one scope and across translation units (tasks #379, #486)"
})
class CppDeclarationsStatementTest {
    @Test
    void eachWrittenDeclarationIntroducesItsOwnOrderedOccurrence() throws Exception {
        new CppDeclarationKindTest().exactIssueExampleClassifiesFourIndependentOrderedOccurrences();
    }

    @Test
    void typeNamesAndObjectAttributesRemainDistinct() throws Exception {
        new CppDeclarationKindTest().initializerOverridesExternAndTypeNamesRemainDistinctFromObjectDefinitions();
    }

}
