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

@Statement(corpus = "cpp/03", id = "16.3.5/1", title = "Lifetime of a Macro Definition")
class CppMacroLifetimeStatementTest {
    @Test
    void ordinarySyntaxUsesEachDefinitionAndNoBindingSurvivesItsTranslationUnit() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("life.cpp", """
                #define VALUE 16
                int before() { return VALUE; }
                #undef VALUE
                #define VALUE 9
                int after() { return VALUE; }
                """)));
            assertEquals(16, DirectiveLifecycleChecks.value(graph, "before").value());
            assertEquals(9, DirectiveLifecycleChecks.value(graph, "after").value());
            DirectiveLifecycleChecks.assertBinding(graph, "before", "VALUE", 2, 1);
            DirectiveLifecycleChecks.assertBinding(graph, "after", "VALUE", 5, 4);
            final var next = parser.parse(new StringSource("next.cpp", """
                #ifdef VALUE
                #error leaked
                #endif
                int independent() { return 8; }
                """));
            assertTrue(com.kniazkov.cpg.analysis.DiagnosticCollector.collect(next).isEmpty());
            assertEquals(8, DirectiveLifecycleChecks.value(next, "independent").value());
            assertEquals(List.of(), DirectiveLifecycleChecks.definitionLines(next, "VALUE"));
        }
    }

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
