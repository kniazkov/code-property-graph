/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.5/2", title = "Parameter Declaration Clauses", missing = {
    "Alias-to-void and additional semantic parameter restrictions (task #376).",
    "Variadic minimum arity, argument processing, defaults and overload selection (tasks #380, #382, #384); canonical function signature (task #373)."
})
class CppParameterClauseStatementTest {
    @Test
    void actualParameterClauses() throws Exception {
        final var evidence = new CppFunctionSuffixTest();
        evidence.actualClauseShapeRangesAndExistingParameterSemantics();
        evidence.invalidVoidAndEllipsisRecoverWithoutDiscardingTheNextFunction();
        evidence.exactParameterClauseCorpus();
        evidence.variadicCompetitorsPreventUnsupportedCallAndConstructorFlow();
        evidence.aliasVoidAndUnknownDoNotCauseGuessedArity();
    }
}
