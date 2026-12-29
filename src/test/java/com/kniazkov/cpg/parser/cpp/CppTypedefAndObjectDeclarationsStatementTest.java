/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7/5", title = "Typedef and Object Declarations", missing = {
    "T2 implicit function-to-pointer conversion in the exact corpus (task #444), and indirect call result/requirements (task #381); the assert expressions are not evaluated.",
    "Function typedef declaration and use (task #377), mixed function/object init-declarator lists (task #551), and repeated declarations/overload resolution (tasks #379, #380)."
})
class CppTypedefAndObjectDeclarationsStatementTest {
    @Test
    void t1ExactCorpusTypedefNameDenotesInt() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().exactTypedefCorpusT1NamesIntAndUsesTheSameCanonicalType();
    }

    @Test
    void t2ExactCorpusFunctionPointerIsAnObjectWithoutImplicitFunctionDecay() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().exactTypedefCorpusT2DeclaresObjectButDoesNotInventDecayOrIndirectCall();
        // The issue's explicitly addressed case proves the type identity;
        // the corpus's different bare-name initializer is not substituted.
        new CppFunctionAddressTest().exactIssueAddressRefersToFunctionAndHasCanonicalPointerType();
    }
}
