/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3/3", title = "Declaration Form and Recursive Procedure", missing = {
    "Grouped recursive type construction, reference, array and function declarators (tasks #349, #351, #352, #372, #375)"
})
class CppRecursiveDeclaratorProcedureStatementTest {
    @Test
    void cvQualifierOfEachPointerLevelRemainsIndependent() throws Exception {
        new CppCvQualifierTest().perStarQualifiersRetainRawOrderAndCanonicalPointerShapeAcrossGroupsAndHeaders();
    }

    @Test
    void recursivePointerLevelsUseCanonicalTypeElements() throws Exception {
        new CppIndependentDeclaratorTypesTest().exactIssueFixtureHasThreeIndependentSyntaxShapesAndCanonicalRecursiveTypes();
    }

    @Test
    void recursiveConstructionWorksInParametersAndIndependentLocalDeclarators() throws Exception {
        new CppIndependentDeclaratorTypesTest().localAndParameterTypesReuseSameCanonicalNodesDespitePermutationAndSeparateDeclarations();
    }

}
