/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.5/1", title = "Lifetime of a Macro Definition", missing = {
    "Check that the replacement after undef is expanded by ordinary syntax, as in the corpus example."
})
class CppMacroLifetimeStatementTest {
    @Test
    void allowsANewDefinitionAfterUndefAndDoesNotLeakIntoTheNextScan() {
        final var source = new StringSource("int f() {\n#define X 1\nreturn 0; }\n#undef X\n#define X 2\n");
        final var snapshot = CppPreprocessor.scan(source);
        assertEquals(List.of("2"), snapshot.macros().get("X").tokens().stream()
            .map(CppPreprocessor.MacroToken::spelling).toList());
        assertEquals(5, snapshot.macros().get("X").range().begin().line());
        assertTrue(CppPreprocessor.scan(new StringSource("")).macros().isEmpty());
    }
}
