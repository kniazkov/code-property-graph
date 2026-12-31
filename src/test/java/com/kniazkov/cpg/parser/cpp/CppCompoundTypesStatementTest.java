/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.2/1", title = "Compound Types", missing = {
    "T2 exact struct syntax, object/pointer type links, named union key and compatible same-scope redeclaration identity with position-sensitive definition visibility are recognized; the exact example’s field access through object/pointer remains unproved (task #392).",
    "Rule 6 union initialization/layout (tasks #479, #385), rule 7 enumeration type (tasks #422, #424), rule 8 non-static member pointer (task #412).",
    "Remaining class scope/access rules, qualified/static member address and linkage (tasks #388, #409, #419, #421, #482), reference binding (task #448), function qualifiers/illegal derived forms (tasks #376, #414)."
})
class CppCompoundTypesStatementTest {
    @Test
    void t1ArrayCompoundType() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().compoundT1ArrayTypeAndArrayOfFunctionPointersHaveOrderedElements();
    }

    @Test
    void t2ClassTypeAndExactCorpusStruct() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().exactCompoundCorpusParsesStructAndPreservesUnprovedMemberAndAddressType();
        new CppFunctionPointerCorpusAcceptanceTest().compoundT2SupportedClassWitnessHasCanonicalClassAndPointerType();
    }

    @Test
    void t3PointerCompoundTypeIncludingFunctionalAndReferenceRules() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().compoundT3PointerFunctionAndReferenceRulesAreSeparateTypeRelations();
    }

    @Test
    void unimplementedCompoundKindsRecoverWithoutFabricatedTypes() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().remainingCompoundKindsDoNotMasqueradeAsProvedTypesAndRecoveryKeepsTail();
    }
}
