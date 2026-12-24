/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.5/8", title = "Parameter Names", missing = {
    "Parameter names of nested function declarators and their end of visibility (tasks #372, #375)"
})
class CppParameterNamesStatementTest {

    @Test
    void parameterNamesAreOptionalAndNeedNotMatchAcrossDeclarations() {
        final var source = new StringSource("int f(int); int f(int p); int f(int x) { return x; }");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var unit = (TranslationUnit) parser.parse(source).root();
            assertEquals(List.of(Optional.empty(), Optional.of("p"), Optional.of("x")),
                unit.functions().stream().map(function -> function.parameters().getFirst().name()).toList());
        }
    }
    @Test
    void visibilityWithinDefinitionAndAfterPrototype() throws Exception {
        final var evidence = new CppParameterScopeTest();
        evidence.exactFixtureAndUnnamedParameterHaveIndependentFunctionScopes();
        evidence.exactCorpusParameterScopeExamples();
        evidence.nestedShadowIsLegalAndPrototypeNameDoesNotEscape();
        evidence.prototypeBoundSeesEarlierParameterAndNameDoesNotEscape();
    }
}
