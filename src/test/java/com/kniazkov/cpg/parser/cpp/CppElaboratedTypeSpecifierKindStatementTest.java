/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.5.3/3", title = "Elaborated Type Specifier Kind", missing = {
    "Enumeration keyword kind matching beyond the exact rejected forward enumeration (tasks #422, #424), and newly introduced, hidden or qualified class names (tasks #389, #390, #409).",
    "Elaborated specifiers in member declarations, parameters, return types, type-ids, friend and template contexts are not generalized (tasks #389, #432, #550).",
    "The exact positive example proves the written class key, lexical name target and canonical object type; member-access typing and assignment or assertion effects remain unproved (task #392)."
})
class CppElaboratedTypeSpecifierKindStatementTest {
    @Test
    void matchingWrittenClassKeyInExactPositiveMarkdownExample() throws Exception {
        CppElaboratedObjectDeclarationTest.assertPositiveMarkdown("7.1.5.3-3");
    }

    @Test
    void mismatchingUnionKeyInUnmodifiedOriginalFailureFixture() throws Exception {
        CppElaboratedObjectDeclarationTest.assertOriginalNegative("7.1.5.3-3");
    }

    @Test
    void compatibleClassStructAndUnionFamilyWithVisibleCvAnchors() throws Exception {
        new CppElaboratedObjectDeclarationTest().compatibleClassStructUnionAndCvPointersUseCanonicalVisibleEarlierAnchor();
    }

    @Test
    void selectedProductsAndUnprovedNameBoundariesDoNotInventBindings() throws Exception {
        final var test = new CppElaboratedObjectDeclarationTest();
        test.syntaxRoundTripSelectedProductsAndDiagnosticSuppressionRetainExactMismatchBoundary();
        test.unknownOrHiddenAndAliasNamesAreNotIntroducedOrGuessed();
        test.includePrefixAndLaterDeclarationDoNotIntroduceOrRetargetUnknownNames();
    }
}
