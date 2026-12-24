/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.4/1", title = "The asm Declaration")
class CppAsmDeclarationStatementTest {
    @Test
    void standardDeclarationFormIsAccepted() throws Exception {
        new CppAsmDeclarationTest().exactIssueFixturePreservesOpaqueDeclarationAndFollowingPrototype();
    }

    @Test
    void implementationDefinedMeaningIsOpaque() throws Exception {
        new CppAsmDeclarationTest().blockAsmStopsProofOfFlowButKeepsLaterNamesAndAdjacentStrings();
        new CppAsmDeclarationTest().malformedAndOutsideProfileAsmRecoverWithoutSwallowingNextDeclaration();
        new CppAsmDeclarationTest().classMemberAsmAndMissingTerminatorsDoNotFabricateDeclarations();
    }
}
