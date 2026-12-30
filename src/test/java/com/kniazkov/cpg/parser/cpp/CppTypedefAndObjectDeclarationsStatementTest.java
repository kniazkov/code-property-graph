/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7/5", title = "Typedef and Object Declarations", missing = {
    "T2 exact fp() now has a proved fixed result type without a selected indirect target; implicit function-to-pointer conversion in its initializer (task #444), general argument conversions and runtime assertion evaluation remain unproved.",
    "Function typedef declaration and use (task #377), mixed function/object init-declarator lists (task #551), and repeated declarations/overload resolution (tasks #379, #380)."
})
class CppTypedefAndObjectDeclarationsStatementTest {
    @Test
    void t1ExactCorpusTypedefNameDenotesInt() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().exactTypedefCorpusT1NamesIntAndUsesTheSameCanonicalType();
    }

    @Test
    void t2ExactCorpusFunctionPointerIsAnObjectWithoutImplicitFunctionDecay() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().exactTypedefCorpusT2TypesIndirectCallWithoutInventingDecayOrTarget();
        // The issue's explicitly addressed case proves the type identity;
        // the corpus's different bare-name initializer is not substituted.
        new CppFunctionAddressTest().exactIssueAddressRefersToFunctionAndHasCanonicalPointerType();
    }
}
