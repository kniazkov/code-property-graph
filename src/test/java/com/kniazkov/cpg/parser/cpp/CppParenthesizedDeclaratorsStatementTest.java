/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3/6", title = "Parenthesized Declarators", missing = {
    "Remaining illegal function declarator forms and function qualifiers (task #376)",
    "Actual binding of reference-to-pointer and subsequent dereference in the example (tasks #448, #449)"
})
class CppParenthesizedDeclaratorsStatementTest {
    @Test
    void parenthesizedReferenceToPointerMatchesUngroupedType() throws Exception {
        new CppReferenceDeclaratorTest().exactFixtureHasCanonicalReferenceAndReferenceToPointerWithGrouping();
        new CppReferenceDeclaratorTest().independentReferenceAndPointerOperatorsApplyBaseAndCvAtCorrectLevel();
    }

    @Test
    void plainObjectGroupingAndMalformedNameRetainExactSourceStructure() throws Exception {
        new CppGroupedDeclaratorTest().exactFixtureHasDifferentGroupingButCanonicalPointerIdentity();
        new CppReferenceDeclaratorTest().malformedGroupedNameRecoversAtFileAndBlockScopeAndStrictEntryRejects();
    }
    @Test
    void arrayPointerAndReferenceBindingChangeOnlyByGrouping() throws Exception {
        new CppRecursiveArrayDeclaratorTest().exactFixtureDistinguishesArrayPointerAndReferenceBeforeAndAfterAnalysis();
    }
    @Test
    void recursiveFunctionSuffixSyntaxRemainsIndependentOfCanonicalTypes() throws Exception {
        new CppRecursiveFunctionDeclaratorTest().namedRecursiveFunctionAndArrayLayersKeepWrittenOrderAndOneName();
    }

    @Test
    void canonicalComplexResultAndFunctionReferenceLayers() throws Exception {
        new CppComplexFunctionResultTest().exactIssueSeparatesReferenceObjectReferenceResultAndNestedFunctionPointer();
    }
}
