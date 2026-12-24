/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.4/5", title = "String Escape Meaning and Size", missing = {
    "Multibyte narrow UCN execution units (task #570)",
    "Raw-only execution units without a Unicode projection (task #571)"
})
class CppStringEscapeMeaningSizeStatementTest {
    @Test
    void actualParserAndGraphRoundTrip() throws Exception {
        new CppStringArrayTest().narrowWideArrayIdentityAndSizes();
    }
}
