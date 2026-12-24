/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3/5", title = "Unadorned Identifier Type", missing = {
    "Remaining named-type contexts, elaborated and enumeration base types (tasks #372, #375, #389, #422)"
})
class CppUnadornedIdentifierTypeStatementTest {
    @Test
    void cvQualifiedBaseOfBareDeclaratorRetainsTypeIdentity() throws Exception {
        new CppCvQualifierTest().exactIssueExampleCanonicalizesConstAndVolatileWithoutChangingRepresentation();
    }

    @Test
    void bareIdentifierInSharedGroupHasUnmodifiedBaseType() throws Exception {
        new CppIndependentDeclaratorTypesTest().exactIssueFixtureHasThreeIndependentSyntaxShapesAndCanonicalRecursiveTypes();
    }

    @Test
    void knownFundamentalAndClassBaseTypesAreNotModified() throws Exception {
        new CppIndependentDeclaratorTypesTest().bareIdentifiersUseCanonicalBaseIncludingKnownClassWithoutPointerModification();
    }

    @Test
    void actualTypedefBasePreservesAliasSemantics() throws Exception {
        new CppTypedefAliasTest().exactFixtureTwoAliasesAndBareNamesShareCanonicalTypes();
    }
    @Test
    void actualNamedParameterBasePreservesTypeAndNameBoundary() throws Exception {
        new CppNamedParameterTest().parameterNameBoundaryAndNearestActualAliasAreIndependent();
    }
}
