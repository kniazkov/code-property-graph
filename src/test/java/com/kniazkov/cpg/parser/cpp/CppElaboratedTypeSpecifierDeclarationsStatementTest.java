/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.5.3/1", title = "Elaborated Type Specifier Declarations", missing = {
    "Friend elaborated declarations and their namespace or member ownership (tasks #432, #434); explicit specializations and explicit instantiations (task #550).",
    "General sole elaborated-type-specifier forms in block, member or qualified contexts, hidden-name handling and enumeration declarations beyond the exact rejected enum E; (tasks #389, #390, #409, #422).",
    "The exact positive example proves forward/definition identity and object type; member-access typing and its assignment and assertion effects remain unproved (task #392)."
})
class CppElaboratedTypeSpecifierDeclarationsStatementTest {
    @Test
    void permittedStandaloneClassKeyIdentifierAndExactNamedTypeFixture() throws Exception {
        new CppNamedTypesAcceptanceTest().exactOriginalGoatHasDistinctWrittenOccurrencesAndCanonicalTypes();
    }

    @Test
    void permittedForwardAndDefinitionInExactPositiveMarkdownExample() throws Exception {
        CppElaboratedObjectDeclarationTest.assertPositiveMarkdown("7.1.5.3-1");
    }

    @Test
    void forbiddenSoleEnumSpecifierInUnmodifiedOriginalFailureFixture() throws Exception {
        CppElaboratedObjectDeclarationTest.assertOriginalNegative("7.1.5.3-1");
    }
}
