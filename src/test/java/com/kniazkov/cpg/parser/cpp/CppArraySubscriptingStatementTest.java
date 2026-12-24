/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.4/6", title = "Array Subscripting", missing = {
    "Explicit pointer-addition and dereference equivalent, including both operand orders (task #444)",
    "Corpus aggregate initialization and element value/designation context (tasks #477, #444, #445)",
    "Enum indices and completeness of dependent/class element types (tasks #422, #386)"
})
class CppArraySubscriptingStatementTest {
    @Test
    void scalarCommutativityAndIntegralIndexKindsDoNotInventElementValues() throws Exception {
        new CppSubscriptTest().scalarCommutativityAndIntegralIndexKindsDoNotInventElementValues();
    }

    @Test
    void commutedGroupedAndPointerOperandsUseCanonicalRowsWithoutInventingBounds() throws Exception {
        new CppSubscriptTest().commutedGroupedAndPointerOperandsUseCanonicalRowsWithoutInventingBounds();
    }

    @Test
    void knownInvalidOperandsHaveExactDiagnosticsAndUnknownNamesAreNotGuessed() throws Exception {
        new CppSubscriptTest().knownInvalidOperandsHaveExactDiagnosticsAndUnknownNamesAreNotGuessed();
    }

    @Test
    void digraphConstAndPointerElementsRetainTypeButNoFabricatedIndexedWrite() throws Exception {
        new CppSubscriptTest().digraphConstAndPointerElementsRetainTypeButNoFabricatedIndexedWrite();
    }

}
