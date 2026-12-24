/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.1/1", title = "Point of Declaration")
class CppPointOfDeclarationStatementTest {
    @Test
    void completeArrayDeclaratorAndSizeofHaveDifferentTargets() throws Exception {
        new CppDeclarationVisibilityTest().completeArrayDeclaratorAndSizeofHaveDifferentTargets();
    }

    @Test
    void groupedPointerDeclaratorBoundaryFollowsItsArraySuffix() throws Exception {
        new CppDeclarationVisibilityTest().groupedPointerDeclaratorBoundaryFollowsItsArraySuffix();
    }

    @Test
    void initializerSeesNewNameWithoutProvingItsIndeterminateValueAndListOrdering() throws Exception {
        new CppDeclarationVisibilityTest().initializerSeesNewNameWithoutProvingItsIndeterminateValueAndListOrdering();
    }

    @Test
    void oneMacroInvocationCanContainSeveralOrderedOccurrences() throws Exception {
        new CppDeclarationVisibilityTest().oneMacroInvocationCanContainSeveralOrderedOccurrences();
    }
}
