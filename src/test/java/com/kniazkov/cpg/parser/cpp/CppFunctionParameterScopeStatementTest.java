/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.2/2", title = "Scope of Function Parameter Names", missing = {
    "Function-try-block parameter scope through the last handler and outermost-handler redeclaration (task #431)"
})
class CppFunctionParameterScopeStatementTest {
    @Test
    void parameterScopeBoundariesAndRecovery() throws Exception {
        final var evidence = new CppParameterScopeTest();
        evidence.exactFixtureAndUnnamedParameterHaveIndependentFunctionScopes();
        evidence.exactCorpusParameterScopeExamples();
        evidence.duplicateParametersAndOutermostRedeclarationAreDiagnosedWithoutGuessing();
        evidence.prototypeBoundSeesEarlierParameterAndNameDoesNotEscape();
        evidence.repeatedPrototypeNameAndConstructorBodyConflictAreSeparateDiagnostics();
    }
}
