/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.1/2", title = "Definition Versus Declaration", missing = {
    "Linkage-specification declaration without initializer or body (task #483)",
    "Using-declaration and using-directive are not definitions (tasks #401, #405)",
    "External static member definition versus its in-class declaration (task #411)"
})
class CppDefinitionVersusDeclarationStatementTest {
    @Test
    void objectAndCallableDeclVersusDefinition() throws Exception {
        new CppDeclarationKindTest().exactIssueExampleClassifiesFourIndependentOrderedOccurrences();
    }

    @Test
    void externInitializerTypedefAndInClassStaticMembers() throws Exception {
        new CppDeclarationKindTest().initializerOverridesExternAndTypeNamesRemainDistinctFromObjectDefinitions();
    }

    @Test
    void namedParameterAndDamagedBodiesRemainConservative() throws Exception {
        new CppDeclarationKindTest().recoveryNeverInventsDefinitionsAndKeepsUnaffectedSiblings();
        new CppDeclarationKindTest().forwardClassDeclaresTypeNameWithoutInventingDefinition();
    }

    @Test
    void namedClassKeyForwardAndEmptyDefinitionOccurSeparately() throws Exception {
        new CppNamedClassOccurrenceTest().exactGoatAndDistinctForwardEmptyBodies();
    }

}
