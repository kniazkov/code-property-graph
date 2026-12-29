/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.1/1", title = "Pointer Declarators", missing = {
    "Complete modifiable-lvalue semantics (task #445)",
    "Qualified function results and remaining function qualifiers and derived-form legality (task #376)"
})
class CppPointerDeclaratorsStatementTest {

    @Test
    void qualifierOnAStarAppliesToPointerNotPointee() throws Exception {
        new CppPointerCvLayersTest().exactIssueFixtureDistinguishesConstPointeeFromConstPointer();
    }

    @Test
    void writablePointeeOfConstPointerAndProtectedPointeeOfOrdinaryPointerAreDistinct() throws Exception {
        new CppPointerCvLayersTest().constPointerDoesNotPreventWritingPotentiallyValidPointeeButConstPointeeRemainsProtected();
    }

    @Test
    void nestedPointerLevelsAreInterpretedInTheirWrittenOrder() throws Exception {
        new CppPointerCvLayersTest().nestedPointerLayersKeepOrderAcrossCanonicalSpellingMacrosAndHeaderTypes();
    }
    @Test
    void groupedDeclaratorsPreserveEachNameAndItsRecursiveType() throws Exception {
        new CppGroupedDeclaratorTest().exactFixtureHasDifferentGroupingButCanonicalPointerIdentity();
        new CppGroupedDeclaratorTest().nestedGroupsKeepIndependentCvLevelsAndSharedSpecifiersAtFileAndBlockScope();
    }

    @Test
    void actualAddressInitializerRetainsItsBoundObjectAndTypedPointer() throws Exception {
        new CppAddressOfTest().actualInitializedCorpusObjectsRetainPointerReassignmentAndMutablePointee();
    }

    @Test
    void directArraySuffixAndIndependentType() throws Exception {
        new CppArrayDeclaratorTest().recursiveArrayPointerReferenceAndCvTypesUseActualOperatorOrder();
    }

    @Test
    void recursiveFunctionSuffixSyntaxRemainsIndependentOfCanonicalTypes() throws Exception {
        new CppRecursiveFunctionDeclaratorTest().cvAndReferencePrefixesRemainSeparateFromFunctionSuffixes();
    }

    @Test
    void canonicalFunctionPointerObjectsAndIndependentDeclarators() throws Exception {
        new CppFunctionPointerObjectTest().exactIssueDistinguishesFunctionObjectArrayAndQualifiedPointer();
    }

    @Test
    void canonicalComplexResultAndFunctionReferenceLayers() throws Exception {
        new CppComplexFunctionResultTest().exactIssueSeparatesReferenceObjectReferenceResultAndNestedFunctionPointer();
    }

    @Test
    void explicitFunctionAddressAndIndirectCallBoundary() throws Exception {
        new CppFunctionAddressTest().exactIssueAddressRefersToFunctionAndHasCanonicalPointerType();
    }
}
