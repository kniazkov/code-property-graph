/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.4/7", title = "Multidimensional Array Conversion", missing = {
    "General value-context array decay and explicit pointer addition/dereference equivalence (task #444)",
    "Corpus indexed assignment and subsequent read without speculative storage effects (task #445)"
})
class CppMultidimensionalArrayConversionStatementTest {
    @Test
    void exactTwoDimensionalFixtureRetainsArrayRowAndElementWithTwoConsumerConversions() throws Exception {
        new CppSubscriptTest().exactTwoDimensionalFixtureRetainsArrayRowAndElementWithTwoConsumerConversions();
    }

    @Test
    void commutedGroupedAndPointerOperandsUseCanonicalRowsWithoutInventingBounds() throws Exception {
        new CppSubscriptTest().commutedGroupedAndPointerOperandsUseCanonicalRowsWithoutInventingBounds();
    }

    @Test
    void sizeofKeepsTheRowTypeAndDoesNotExecuteEitherIndexOperand() throws Exception {
        new CppSubscriptTest().sizeofKeepsTheRowTypeAndDoesNotExecuteEitherIndexOperand();
    }

}
