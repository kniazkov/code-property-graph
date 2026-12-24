/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.3/1", title = "Function Prototype Scope", missing = {
    "Nearest enclosing function declarator for nested function declarator syntax (tasks #372, #375)",
    "Unresolved-name diagnostics after the prototype in a proven complete context (task #439)"
})
class CppFunctionPrototypeScopeStatementTest {
    @Test
    void parameterScopeBoundariesAndRecovery() throws Exception {
        final var evidence = new CppParameterScopeTest();
        evidence.exactFixtureAndUnnamedParameterHaveIndependentFunctionScopes();
        evidence.exactCorpusParameterScopeExamples();
        evidence.nestedShadowIsLegalAndPrototypeNameDoesNotEscape();
        evidence.prototypeBoundSeesEarlierParameterAndNameDoesNotEscape();
        evidence.repeatedPrototypeNameAndConstructorBodyConflictAreSeparateDiagnostics();
    }
}
