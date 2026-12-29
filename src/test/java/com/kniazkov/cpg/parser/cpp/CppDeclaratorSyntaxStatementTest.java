/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8/4", title = "Declarator Syntax", missing = {
    "Remaining parameter restrictions/type definitions and function qualifiers (tasks #630, #631, #414)",
    "Qualified pointer-to-member syntax and owner (task #412)"
})
class CppDeclaratorSyntaxStatementTest {
    @Test
    void recursiveArrayPointerReferenceAndCvTypesUseActualOperatorOrder() throws Exception {
        new CppArrayDeclaratorTest().recursiveArrayPointerReferenceAndCvTypesUseActualOperatorOrder();
    }

    @Test
    void sharedSpecifiersAndDigraphSuffixesPreserveIndependentDeclarators() throws Exception {
        new CppArrayDeclaratorTest().sharedSpecifiersAndDigraphSuffixesPreserveIndependentDeclarators();
    }

    @Test
    void recursiveFunctionSuffixSyntaxRemainsIndependentOfCanonicalTypes() throws Exception {
        new CppRecursiveFunctionDeclaratorTest().namedRecursiveFunctionAndArrayLayersKeepWrittenOrderAndOneName();
    }

    @Test
    void canonicalFunctionPointerObjectsAndIndependentDeclarators() throws Exception {
        new CppFunctionPointerObjectTest().exactIssueDistinguishesFunctionObjectArrayAndQualifiedPointer();
    }

    @Test
    void canonicalComplexResultAndFunctionReferenceLayers() throws Exception {
        new CppComplexFunctionResultTest().invalidDirectFunctionArrayOrReferenceToVoidLeavesFollowingResultAvailable();
    }

    @Test
    void recursiveFunctionResultRestrictionHasExactDiagnosticAndNoFalseType() throws Exception {
        new CppFunctionResultRestrictionsTest().nestedForbiddenResultsAndArraysUseExactOffendingSuffixButUnknownShapesStayUnknown();
    }
}
