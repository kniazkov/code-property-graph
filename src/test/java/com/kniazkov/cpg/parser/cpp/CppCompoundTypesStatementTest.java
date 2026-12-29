/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.2/1", title = "Compound Types", missing = {
    "T2 exact struct syntax and class/union kinds (task #385), and the exact example's field access through object/pointer (task #392). A separate supported class witness does not replace the corpus.",
    "Rule 6 union kind/initialization (tasks #385, #479), rule 7 enumeration type (tasks #422, #424), rule 8 non-static member pointer (task #412).",
    "Remaining class scope/access rules, qualified/static member address and linkage (tasks #388, #409, #419, #421, #482), reference binding (task #448), function qualifiers/illegal derived forms (tasks #376, #414)."
})
class CppCompoundTypesStatementTest {
    @Test
    void t1ArrayCompoundType() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().compoundT1ArrayTypeAndArrayOfFunctionPointersHaveOrderedElements();
    }

    @Test
    void t2ClassTypeAndExactCorpusStructRecovery() throws Exception {
        new CppFunctionPointerCorpusAcceptanceTest().exactCompoundCorpusRecoversStructAndPreservesUnprovedMemberAndPointerSyntax();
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
