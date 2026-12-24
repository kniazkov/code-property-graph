/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8/4", title = "Declarator Syntax", missing = {
    "Function declarator suffix forms (tasks #372, #375)",
    "Qualified pointer-to-member syntax and owner (task #412)"
})
class CppDeclaratorSyntaxStatementTest {
    @Test
    void recursiveArrayPointerReferenceAndCvTypesUseActualOperatorOrder() throws Exception {
        new CppArrayDeclaratorTest().recursiveArrayPointerReferenceAndCvTypesUseActualOperatorOrder();
    }

    @Test
    void sharedSpecifiersAndDigraphSuffixesPreserveIndependentDeclarators() throws Exception {
        new CppArrayDeclaratorTest().sharedSpecifiersAndDigraphSuffixesPreserveIndependentDeclarators();
    }

}
