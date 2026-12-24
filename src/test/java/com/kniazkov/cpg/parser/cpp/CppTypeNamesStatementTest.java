/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.1/1", title = "Type Names", missing = {
    "Type-id syntax in new and typeid (tasks #597, #598), and function abstract declarators (tasks #372, #375)"
})
class CppTypeNamesStatementTest {
    @Test
    void t1ExplicitCastRetainsItsTypeIdAndOriginalOperand() throws Exception {
        final var evidence = new CppExplicitTypeIdTest();
        evidence.fundamentalTargetAndActualCorpusAreSyntacticNotInferredConversions();
        evidence.exactFixtureRetainsActualNamedTargetAndSeparateOperand();
        evidence.aliasCvAndAbstractModifiersReuseCanonicalTypes();
    }

    @Test
    void t2SizeofPointerTypeIdDoesNotExecuteAnOperand() throws Exception {
        new CppSizeofTest().exactFixtureDistinguishesTypeAndUnevaluatedExpressionWithTargetDependentValues();
    }
    @Test
    void namedSizeofTypeIdUsesContextWithoutInventingAnOperand() throws Exception {
        final var evidence = new CppContextualSizeofTest();
        evidence.exactParentFixtureRetainsDefiniteNamedTypeAndCastOperand();
        evidence.sameSpanAlternativesAreIndependentAndOnlyActualCategoryBinds();
        evidence.unknownAndProvedInvalidTypeNeverInventValueFallbackOrExecution();
    }
}
