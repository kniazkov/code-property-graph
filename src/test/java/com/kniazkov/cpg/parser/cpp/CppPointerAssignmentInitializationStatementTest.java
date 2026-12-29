/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.1/3", title = "Pointer Assignment and Initialization", missing = {
    "Full modifiable-lvalue and non-address RHS assignment semantics (task #445)",
    "Null pointer constants, general scalar/pointer qualification conversions including safe multi-level cases, and unambiguous accessible derived-to-base paths (tasks #465, #450, #438)",
    "Object-pointer to void* conversion (task #466)",
    "General initialization contexts and applicable conversion selection (tasks #468, #469)"
})
class CppPointerAssignmentInitializationStatementTest {
    @Test
    void exactIssueFormsUseTheSameCanonicalPointerAndSeparateNames() throws Exception {
        new CppAddressOfTest().issueFixtureResolvesExactAddressedNamesAndCanonicalPointerAssignment();
    }

    @Test
    void initializedCorpusObjectReassignmentRetainsTheNewestPointerDefinition() throws Exception {
        new CppAddressOfTest().actualInitializedCorpusObjectsRetainPointerReassignmentAndMutablePointee();
    }

    @Test
    void provenImmediatePointeeQualificationAddsButNeverDropsCv() throws Exception {
        new CppAddressOfTest().constQualificationIsOnPointeeAndOnlyProvenImmediateCvAdditionConverts();
    }

    @Test
    void explicitFunctionAddressAndIndirectCallBoundary() throws Exception {
        new CppFunctionAddressTest().fixedMismatchHasPreciseDiagnosticsButUnknownAndAmbiguousAreNotMismatch();
    }
}
