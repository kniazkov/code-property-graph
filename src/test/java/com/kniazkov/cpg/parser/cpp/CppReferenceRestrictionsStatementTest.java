/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.2/4", title = "Reference Restrictions", missing = {
    "Required initializer and exceptions for extern, members, parameters and results (tasks #448, #372, #375)",
    "Actual binding to a valid object or function, later reference use and alias restrictions (tasks #448, #449, #367)"
})
class CppReferenceRestrictionsStatementTest {
    @Test
    void exactFixtureDistinguishesArrayPointerAndReferenceBeforeAndAfterAnalysis() throws Exception {
        new CppRecursiveArrayDeclaratorTest().exactFixtureDistinguishesArrayPointerAndReferenceBeforeAndAfterAnalysis();
    }

    @Test
    void rejectedReferenceAndVoidArrangementsDoNotPreventValidVoidPointerArrayOrLaterNames() throws Exception {
        new CppRecursiveArrayDeclaratorTest().rejectedReferenceAndVoidArrangementsDoNotPreventValidVoidPointerArrayOrLaterNames();
    }

    @Test
    void nestedReferenceAndReferenceToPointerRestrictionUseActualSyntax() throws Exception {
        new CppReferenceDeclaratorTest().impossibleReferenceTypeAndDirectCvAreDiagnosedAtActualOperators();
        new CppReferenceDeclaratorTest().exactFixtureHasCanonicalReferenceAndReferenceToPointerWithGrouping();
    }

}
