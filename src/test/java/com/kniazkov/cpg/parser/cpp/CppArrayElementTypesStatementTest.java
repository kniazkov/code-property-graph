/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.4/2", title = "Array Element Types", missing = {
    "Struct/union and incomplete class element forms, enum and member-pointer elements (tasks #385, #386, #422, #412)",
    "Corpus indexed assignment and null-pointer conversion (tasks #445, #465)"
})
class CppArrayElementTypesStatementTest {
    @Test
    void recursivelyNestedPointersAndArraysRetainExactElementLayers() throws Exception {
        new CppRecursiveArrayDeclaratorTest().recursivelyNestedPointersAndArraysRetainExactElementLayers();
    }

    @Test
    void rejectedReferenceAndVoidArrangementsDoNotPreventValidVoidPointerArrayOrLaterNames() throws Exception {
        new CppRecursiveArrayDeclaratorTest().rejectedReferenceAndVoidArrangementsDoNotPreventValidVoidPointerArrayOrLaterNames();
    }

    @Test
    void subscriptPreservesExactElementTypeAndWrittenContext() throws Exception {
        new CppSubscriptTest().digraphConstAndPointerElementsRetainTypeButNoFabricatedIndexedWrite();
    }

}
