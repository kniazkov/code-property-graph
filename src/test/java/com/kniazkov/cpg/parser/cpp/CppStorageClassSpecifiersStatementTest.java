/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.1/1", title = "Storage Class Specifiers", missing = {
    "Names introduced by other specifiers and anonymous-union member injection (task #391)",
    "Storage-class specifier excluded in explicit specialization/instantiation syntax (task #550)"
})
class CppStorageClassSpecifiersStatementTest {
    @Test
    void storageClassesApplyOnlyToDeclaredNames() throws Exception {
        new CppDeclarationSpecifierTest().writtenOrderAndCanonicalBaseRemainIndependentAcrossMacrosFunctionsAndParameters();
    }

    @Test
    void conflictingStorageAndTypedefAreRejectedWithoutInventingNames() throws Exception {
        new CppDeclarationSpecifierTest().conflictsHaveOnePrimaryDiagnosticAndRecoveredSlotsNeverInheritStorage();
        new CppDeclarationSpecifierTest().ordinaryStorageSpecifierCannotStandWithoutADeclarator();
    }

    @Test
    void globalStaticAnonymousUnionIsTheEmptyDeclaratorListException() throws Exception {
        final var test = new CppAnonymousUnionTest();
        test.exactGoatPreservesStaticAnonymousUnionAndRejectsExternWithoutLosingTail();
        test.allOtherStandaloneGlobalStorageFormsAreRejectedAtTheirWrittenKeyword();
    }

}
