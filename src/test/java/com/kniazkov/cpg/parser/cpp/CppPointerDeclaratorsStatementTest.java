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
    "Function derived declarator forms (tasks #372, #375)"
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

}
