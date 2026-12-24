/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.2/2", title = "Recursive Type Construction", missing = {
    "Recursive function and member-pointer types and their restrictions (tasks #372, #375, #412)",
    "Complete dependent array/reference element and binding restrictions (tasks #386, #448, #563)"
})
class CppRecursiveTypeConstructionStatementTest {
    @Test
    void recursivelyNestedPointersAndArraysRetainExactElementLayers() throws Exception {
        new CppRecursiveArrayDeclaratorTest().recursivelyNestedPointersAndArraysRetainExactElementLayers();
    }

    @Test
    void exactFixtureDistinguishesArrayPointerAndReferenceBeforeAndAfterAnalysis() throws Exception {
        new CppRecursiveArrayDeclaratorTest().exactFixtureDistinguishesArrayPointerAndReferenceBeforeAndAfterAnalysis();
    }

    @Test
    void rejectedReferenceAndVoidArrangementsDoNotPreventValidVoidPointerArrayOrLaterNames() throws Exception {
        new CppRecursiveArrayDeclaratorTest().rejectedReferenceAndVoidArrangementsDoNotPreventValidVoidPointerArrayOrLaterNames();
    }

}
