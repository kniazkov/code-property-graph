/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7/6", title = "Object Declarations and Definitions", missing = {
    "Storage and initialization semantics of definitions, including static objects and subobjects (tasks #453, #454, #471, #472)",
    "External static member definition and linkage-specification declaration (tasks #411, #483)"
})
class CppObjectDefinitionsStatementTest {
    @Test
    void externWithoutInitializerDoesNotDefineAnObject() throws Exception {
        new CppDeclarationKindTest().exactIssueExampleClassifiesFourIndependentOrderedOccurrences();
    }

    @Test
    void objectWithInitializerAndEmptyFunctionBodyAreDefinitions() throws Exception {
        new CppDeclarationKindTest().initializerOverridesExternAndTypeNamesRemainDistinctFromObjectDefinitions();
    }

}
